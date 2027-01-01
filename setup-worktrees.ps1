[CmdletBinding()]
param(
    [switch]$DryRun
)

$ErrorActionPreference = 'Stop'
$startingLocation = Get-Location

$MinecraftBranches = @(
    'minecraft/1.20'
    'minecraft/1.20.2'
    'minecraft/1.20.5'
    'minecraft/1.21'
    'minecraft/1.21.1'
    'minecraft/1.21.2'
    'minecraft/1.21.4'
    'minecraft/1.21.5'
    'minecraft/1.21.6'
    'minecraft/1.21.9'
    'minecraft/1.21.11'
    'minecraft/26.1'
    'minecraft/26.2'
    'minecraft/26.3'
    'minecraft/26.4'
)

function Invoke-Git {
    param(
        [Parameter(Mandatory = $true)]
        [string[]]$Arguments
    )

    $output = @(& git @Arguments 2>&1)
    $exitCode = $LASTEXITCODE
    if ($exitCode -ne 0) {
        $details = ($output | ForEach-Object { $_.ToString() }) -join [Environment]::NewLine
        throw "git $($Arguments -join ' ') failed with exit code $exitCode.$([Environment]::NewLine)$details"
    }

    return @($output | ForEach-Object { $_.ToString() })
}

function Get-WorktreeRecords {
    $lines = Invoke-Git @('worktree', 'list', '--porcelain')
    $records = @()
    $record = @{}

    foreach ($line in $lines) {
        if ([string]::IsNullOrWhiteSpace($line)) {
            if ($record.ContainsKey('Path')) {
                $records += [pscustomobject]@{
                    Path   = $record['Path']
                    Branch = $record['Branch']
                }
            }
            $record = @{}
            continue
        }

        if ($line.StartsWith('worktree ')) {
            $record['Path'] = $line.Substring(9)
        }
        elseif ($line.StartsWith('branch ')) {
            $record['Branch'] = $line.Substring(7)
        }
        elseif ($line -eq 'detached') {
            $record['Branch'] = '<detached>'
        }
    }

    if ($record.ContainsKey('Path')) {
        $records += [pscustomobject]@{
            Path   = $record['Path']
            Branch = $record['Branch']
        }
    }

    return $records
}

function Get-NormalizedPathKey {
    param([Parameter(Mandatory = $true)][string]$Path)

    return [IO.Path]::GetFullPath($Path).TrimEnd([IO.Path]::DirectorySeparatorChar).ToUpperInvariant()
}

try {
    Set-Location -LiteralPath $PSScriptRoot
    $repoRoot = @(Invoke-Git @('rev-parse', '--show-toplevel'))[0]
    $repoRoot = [IO.Path]::GetFullPath($repoRoot)
    $containerRoot = Split-Path -Parent $repoRoot
    $expectedDevPath = Join-Path $containerRoot 'dev'

    if ((Get-NormalizedPathKey $repoRoot) -ne (Get-NormalizedPathKey $expectedDevPath)) {
        throw "Run this script from the Aube/dev worktree. Current repository root: $repoRoot"
    }

    $currentBranch = @(Invoke-Git @('symbolic-ref', '--quiet', '--short', 'HEAD'))[0]
    if ($currentBranch -ne 'dev') {
        throw "The main worktree must be on branch 'dev'. Current branch: $currentBranch"
    }

    $remoteUrl = @(Invoke-Git @('remote', 'get-url', 'origin'))[0]
    if ([string]::IsNullOrWhiteSpace($remoteUrl)) {
        throw "Git remote 'origin' is not configured."
    }

    $dirtyDev = @(Invoke-Git @('status', '--porcelain'))
    if ($dirtyDev.Count -gt 0) {
        Write-Warning "The dev worktree has $($dirtyDev.Count) changed or untracked entries. They will be left untouched."
    }

    if ($DryRun) {
        Write-Host 'DryRun: using cached origin refs; no network fetch or local change will occur.'
        $remoteBranches = @(Invoke-Git @('for-each-ref', '--format=%(refname:short)', 'refs/remotes/origin/minecraft'))
        $remoteBranches = @($remoteBranches | ForEach-Object { $_ -replace '^origin/', '' })
    }
    else {
        Write-Host 'Fetching branch references from origin (no branches will be pushed or pruned).'
        $null = Invoke-Git @('fetch', 'origin')
        $remoteBranches = @(Invoke-Git @('for-each-ref', '--format=%(refname:short)', 'refs/remotes/origin/minecraft'))
        $remoteBranches = @($remoteBranches | ForEach-Object { $_ -replace '^origin/', '' })
    }

    $remoteSet = @{}
    foreach ($branch in $remoteBranches) {
        $remoteSet[$branch] = $true
    }

    $missingBranches = @($MinecraftBranches | Where-Object { -not $remoteSet.ContainsKey($_) })
    Write-Host "Expected Minecraft branches: $($MinecraftBranches.Count)"
    Write-Host "Available on origin: $($MinecraftBranches.Count - $missingBranches.Count)"
    if ($missingBranches.Count -gt 0) {
        Write-Host 'Missing remote branches:'
        foreach ($branch in $missingBranches) {
            Write-Host "  $branch"
        }
        throw 'No worktrees were added. Publish the missing branches to origin, then run this script again.'
    }

    $localBranches = @(Invoke-Git @('for-each-ref', '--format=%(refname:short)', 'refs/heads/minecraft'))
    $localBranchSet = @{}
    foreach ($branch in $localBranches) {
        $localBranchSet[$branch] = $true
    }

    $worktrees = @(Get-WorktreeRecords)
    $worktreeByPath = @{}
    $worktreeByBranch = @{}
    foreach ($worktree in $worktrees) {
        $pathKey = Get-NormalizedPathKey $worktree.Path
        $worktreeByPath[$pathKey] = $worktree
        if (-not [string]::IsNullOrWhiteSpace($worktree.Branch)) {
            $worktreeByBranch[$worktree.Branch] = $worktree.Path
        }
    }

    $plan = @()
    $conflicts = @()
    foreach ($branch in $MinecraftBranches) {
        $version = $branch.Substring('minecraft/'.Length)
        $targetPath = Join-Path $containerRoot $version
        $targetKey = Get-NormalizedPathKey $targetPath

        if ($worktreeByPath.ContainsKey($targetKey)) {
            $registeredBranch = $worktreeByPath[$targetKey].Branch
            if ($registeredBranch -ne "refs/heads/$branch") {
                $conflicts += "$targetPath is registered to $registeredBranch, expected refs/heads/$branch"
            }
            else {
                $plan += [pscustomobject]@{ Branch = $branch; Path = $targetPath; Action = 'Skip' }
            }
            continue
        }

        if (Test-Path -LiteralPath $targetPath) {
            $conflicts += "$targetPath exists but is not the expected registered worktree"
            continue
        }

        if ($worktreeByBranch.ContainsKey("refs/heads/$branch")) {
            $conflicts += "$branch is already checked out at $($worktreeByBranch["refs/heads/$branch"])"
            continue
        }

        $action = if ($localBranchSet.ContainsKey($branch)) { 'AddLocalBranch' } else { 'AddTrackingBranch' }
        $plan += [pscustomobject]@{ Branch = $branch; Path = $targetPath; Action = $action }
    }

    if ($conflicts.Count -gt 0) {
        Write-Host 'Path or branch conflicts found during preflight:'
        foreach ($conflict in $conflicts) {
            Write-Host "  $conflict"
        }
        throw 'Preflight failed. No worktrees were added.'
    }

    Write-Host 'Planned worktree layout:'
    foreach ($item in $plan) {
        Write-Host ("  {0,-18} {1,-18} {2}" -f $item.Action, $item.Branch, $item.Path)
    }

    if ($DryRun) {
        Write-Host 'DryRun complete. No local refs, files, or worktrees were changed.'
        exit 0
    }

    foreach ($item in $plan) {
        if ($item.Action -eq 'Skip') {
            Write-Host "Already present: $($item.Branch) at $($item.Path)"
            continue
        }

        Write-Host "Adding $($item.Branch) at $($item.Path)"
        if ($item.Action -eq 'AddLocalBranch') {
            $null = Invoke-Git @('worktree', 'add', $item.Path, $item.Branch)
        }
        else {
            $null = Invoke-Git @('worktree', 'add', '--track', '-b', $item.Branch, $item.Path, "origin/$($item.Branch)")
        }
    }

    $finalWorktrees = @(Get-WorktreeRecords)
    $finalPathSet = @{}
    foreach ($worktree in $finalWorktrees) {
        $finalPathSet[(Get-NormalizedPathKey $worktree.Path)] = $worktree.Branch
    }
    foreach ($item in $plan) {
        $targetKey = Get-NormalizedPathKey $item.Path
        if (-not $finalPathSet.ContainsKey($targetKey) -or $finalPathSet[$targetKey] -ne "refs/heads/$($item.Branch)") {
            throw "Final verification failed for $($item.Branch) at $($item.Path)"
        }
    }

    Write-Host 'Worktree setup complete. All expected Minecraft branches are registered under Aube/.'
}
catch {
    Write-Error $_.Exception.Message
    exit 1
}
finally {
    Set-Location -LiteralPath $startingLocation.Path
}
