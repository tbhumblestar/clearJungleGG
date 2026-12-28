# Replay experiment helper (docs/14_GAME_CLIENT_API.md, section 2)
# Run with Windows PowerShell 5.1 (powershell.exe). PowerShell 7 ignores the certificate setting below.
# ASCII only: Windows PowerShell 5.1 misreads UTF-8 files without a BOM.
# Never print the lockfile password. This repository is public.
#
#   .\replay-test.ps1 status
#   .\replay-test.ps1 recent
#   .\replay-test.ps1 metadata -GameId 1234567890
#   .\replay-test.ps1 download -GameId 1234567890
#   .\replay-test.ps1 watch    -GameId 1234567890
#requires -PSEdition Desktop
param(
    [Parameter(Mandatory = $true)]
    [ValidateSet('status', 'recent', 'metadata', 'download', 'watch')]
    [string]$Action,
    [long]$GameId,
    [string]$LolPath = 'E:\Riot Games\League of Legends'
)

$ErrorActionPreference = 'Stop'

if ($Action -in 'metadata', 'download', 'watch' -and $GameId -le 0) {
    throw "-GameId is required for '$Action'."
}

$lockfile = Join-Path $LolPath 'lockfile'
if (-not (Test-Path $lockfile)) {
    throw 'lockfile not found. Start the League client and log in first.'
}

# The client keeps the lockfile open, so allow shared access when reading.
$stream = [IO.File]::Open($lockfile, 'Open', 'Read', 'ReadWrite')
try {
    $reader = New-Object IO.StreamReader($stream)
    $parts = $reader.ReadToEnd().Trim().Split(':')
} finally {
    $stream.Dispose()
}
if ($parts.Count -ne 5) { throw 'Unexpected lockfile format.' }
$baseUrl = 'https://127.0.0.1:{0}' -f $parts[2]
$token = [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes('riot:' + $parts[3]))
$headers = @{ Authorization = "Basic $token"; Accept = 'application/json' }

# The client uses a self-signed certificate. Trust it for 127.0.0.1 only.
if (-not ('LocalCertPolicy' -as [type])) {
    Add-Type @'
using System.Net;
using System.Security.Cryptography.X509Certificates;
public class LocalCertPolicy : ICertificatePolicy {
    public bool CheckValidationResult(ServicePoint sp, X509Certificate cert, WebRequest req, int problem) {
        return problem == 0 || req.RequestUri.Host == "127.0.0.1";
    }
}
'@
}
[Net.ServicePointManager]::CertificatePolicy = New-Object LocalCertPolicy
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

function Invoke-Lcu([string]$Method, [string]$Path, $Body) {
    $request = @{ Method = $Method; Uri = "$baseUrl$Path"; Headers = $headers; TimeoutSec = 15 }
    if ($null -ne $Body) {
        $request.Body = ($Body | ConvertTo-Json -Compress)
        $request.ContentType = 'application/json'
    }
    try {
        Invoke-RestMethod @request
    } catch {
        $code = if ($_.Exception.Response) { [int]$_.Exception.Response.StatusCode } else { 'no response' }
        throw "$Method $Path failed ($code): $($_.ErrorDetails.Message) $($_.Exception.Message)"
    }
}

$replayBody = @{ componentType = 'replay-button_match-history' }

switch ($Action) {
    'status' {
        "Gameflow phase: $(Invoke-Lcu GET '/lol-gameflow/v1/gameflow-phase')"
        'Replay configuration:'
        Invoke-Lcu GET '/lol-replays/v1/configuration' | ConvertTo-Json -Depth 5
    }
    'recent' {
        $history = Invoke-Lcu GET '/lol-match-history/v1/products/lol/current-summoner/matches?begIndex=0&endIndex=9'
        $history.games.games |
            Select-Object gameId, queueId, gameVersion, gameDuration, gameCreationDate |
            Format-Table -AutoSize
    }
    'metadata' {
        Invoke-Lcu GET "/lol-replays/v1/metadata/$GameId" | ConvertTo-Json -Depth 5
    }
    'download' {
        Invoke-Lcu POST "/lol-replays/v1/rofls/$GameId/download" $replayBody
        'Download requested. Check progress with: metadata'
    }
    'watch' {
        $phase = Invoke-Lcu GET '/lol-gameflow/v1/gameflow-phase'
        if ($phase -in 'Matchmaking', 'ReadyCheck', 'ChampSelect', 'GameStart', 'InProgress', 'Reconnect') {
            throw "Not starting a replay during a live game or queue (phase: $phase)."
        }
        Invoke-Lcu POST "/lol-replays/v1/rofls/$GameId/watch" $replayBody
        'Watch requested.'
    }
}
