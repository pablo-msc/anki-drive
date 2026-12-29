# Fetches English IPA pronunciations from Wiktionary for every term in terms.txt and writes
# wiktionary_ipa.json next to this script. Run from anywhere:
#   pwsh tools/lexicon/fetch_wiktionary.ps1
# Wiktionary content is CC BY-SA 4.0 (https://en.wiktionary.org).

$ErrorActionPreference = 'Stop'
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$terms = Get-Content (Join-Path $here 'terms.txt') |
    ForEach-Object { $_.Trim() } |
    Where-Object { $_ -and -not $_.StartsWith('#') } |
    Select-Object -Unique

$headers = @{ 'User-Agent' = 'AnkiDriveLexiconBuilder/1.0 (offline TTS pronunciation list)' }

# Accent preference: Australian, then British, then anything unmarked, then US.
function Get-AccentRank([string]$accent) {
    if (-not $accent) { return 2 }
    $a = $accent.ToLowerInvariant()
    if ($a -match 'au|austral|gena') { return 0 }
    if ($a -match 'uk|rp|brit|gb|england|ssb') { return 1 }
    if ($a -match 'us|ga|genam|america|canad') { return 4 }
    return 3
}

function Get-EnglishSection([string]$wikitext) {
    $m = [regex]::Match($wikitext, '(?ms)^==\s*English\s*==\s*$(.*?)(?=^==[^=]|\z)')
    if ($m.Success) { return $m.Groups[1].Value }
    return $null
}

function Get-BestIpa([string]$section) {
    $best = $null
    foreach ($line in $section -split "`n") {
        if ($line -notmatch '\{\{IPA\|en\|') { continue }
        $lineAccent = ''
        $am = [regex]::Match($line, '\{\{(?:a|accent)\|([^}]*)\}\}')
        if ($am.Success) { $lineAccent = $am.Groups[1].Value }
        foreach ($t in [regex]::Matches($line, '\{\{IPA\|en\|([^}]*)\}\}')) {
            $params = $t.Groups[1].Value -split '\|'
            $accent = $lineAccent
            foreach ($p in $params) { if ($p -match '^a=(.*)$') { $accent = $Matches[1] } }
            $ipa = $params | Where-Object { $_ -match '^[/\[]' } | Select-Object -First 1
            if (-not $ipa) { continue }
            $rank = Get-AccentRank $accent
            if (-not $best -or $rank -lt $best.rank) {
                $best = [pscustomobject]@{ ipa = $ipa; accent = $accent; rank = $rank }
            }
        }
    }
    return $best
}

$result = [ordered]@{}
$missing = @()
for ($i = 0; $i -lt $terms.Count; $i += 50) {
    $batch = $terms[$i..([Math]::Min($i + 49, $terms.Count - 1))]
    $titles = [uri]::EscapeDataString(($batch -join '|'))
    $url = "https://en.wiktionary.org/w/api.php?action=query&prop=revisions&rvprop=content&rvslots=main&format=json&formatversion=2&redirects=1&titles=$titles"
    $resp = Invoke-RestMethod -Uri $url -Headers $headers
    # Map normalized/redirected titles back to the requested term.
    $back = @{}
    foreach ($t in $batch) { $back[$t] = $t }
    foreach ($n in @($resp.query.normalized) + @($resp.query.redirects)) {
        if ($n -and $n.from) { $back[$n.to] = $back[$n.from] ?? $n.from }
    }
    foreach ($page in $resp.query.pages) {
        $term = $back[$page.title] ?? $page.title
        if ($page.missing) { continue }
        $text = $page.revisions[0].slots.main.content
        $section = Get-EnglishSection $text
        if (-not $section) { continue }
        $best = Get-BestIpa $section
        if ($best) {
            $result[$term] = [ordered]@{ ipa = $best.ipa; accent = $best.accent }
        }
    }
    Start-Sleep -Milliseconds 500
}

foreach ($t in $terms) { if (-not $result.Contains($t)) { $missing += $t } }
$out = Join-Path $here 'wiktionary_ipa.json'
$result | ConvertTo-Json -Depth 4 | Set-Content -Path $out -Encoding utf8
"found $($result.Count) of $($terms.Count); written $out"
"missing: $($missing -join ', ')"
