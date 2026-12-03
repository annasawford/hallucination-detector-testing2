param([string]$DataDirectory = $PSScriptRoot)

# Offline structural/provenance checks. This does not predict any claim's verdict.
$ErrorActionPreference = 'Stop'
function Require($Condition, [string]$Message) {
    if (-not $Condition) { throw $Message }
}

# Match Java's checksum rule exactly: ignore CRLF versus LF, preserving every other byte.
function Get-EvidenceChecksum([string]$Path) {
    $bytes = [System.IO.File]::ReadAllBytes($Path)
    $normalized = New-Object System.IO.MemoryStream
    $sha = [System.Security.Cryptography.SHA256]::Create()
    try {
        for ($i = 0; $i -lt $bytes.Length; $i++) {
            if ($bytes[$i] -eq 13 -and ($i + 1) -lt $bytes.Length -and $bytes[$i + 1] -eq 10) { continue }
            $normalized.WriteByte($bytes[$i])
        }
        return ([System.BitConverter]::ToString($sha.ComputeHash($normalized.ToArray()))).Replace('-', '').ToLowerInvariant()
    } finally {
        $sha.Dispose()
        $normalized.Dispose()
    }
}

$originalPath = Join-Path $DataDirectory 'fever_sample_20.jsonl'
$evidencePath = Join-Path $DataDirectory 'fever_sample_20_evidence.jsonl'
$manifestPath = Join-Path $DataDirectory 'fever_sample_20_evidence.manifest.json'
$manifest = Get-Content -LiteralPath $manifestPath -Raw -Encoding UTF8 | ConvertFrom-Json
Require ($manifest.checksum_normalization -eq 'CRLF-to-LF') 'Unknown evaluation checksum format.'
Require ((Get-EvidenceChecksum $originalPath) -eq $manifest.source_sha256) 'Original sample checksum mismatch.'
Require ((Get-EvidenceChecksum $evidencePath) -eq $manifest.evidence_sha256) 'Evidence dataset checksum mismatch.'

$original = @(Get-Content -LiteralPath $originalPath -Encoding UTF8 | Where-Object { $_.Trim() } | ForEach-Object { $_ | ConvertFrom-Json })
$records = @(Get-Content -LiteralPath $evidencePath -Encoding UTF8 | Where-Object { $_.Trim() } | ForEach-Object { $_ | ConvertFrom-Json })
Require ($original.Count -eq 20 -and $records.Count -eq $original.Count) 'Expected the original 20 records, with none omitted.'
Require (@($records.id | Sort-Object -Unique).Count -eq $records.Count) 'Duplicate evidence record IDs.'
$originalById = @{}
foreach ($record in $original) { $originalById[[long]$record.id] = $record }

foreach ($record in $records) {
    $sourceRecord = $originalById[[long]$record.id]
    Require ($null -ne $sourceRecord) "Unknown FEVER ID: $($record.id)"
    Require ($record.schema_version -eq 1) "Unsupported evidence format: $($record.id)"
    Require ($record.claim -ceq $sourceRecord.claim) "Changed original claim: $($record.id)"
    Require ($record.label -ceq $sourceRecord.label) "Changed original label: $($record.id)"
    Require ($record.verifiable -ceq $sourceRecord.verifiable) "Changed verifiability: $($record.id)"
    $oldReferences = ConvertTo-Json -InputObject $sourceRecord.evidence -Depth 20 -Compress
    $newReferences = ConvertTo-Json -InputObject $record.original_fever_evidence -Depth 20 -Compress
    Require ($oldReferences -ceq $newReferences) "Changed original evidence annotations: $($record.id)"
    Require ($record.eligible_for_evaluation -is [bool]) "Missing explicit scoring eligibility: $($record.id)"
    Require (-not [string]::IsNullOrWhiteSpace($record.review_note)) "Missing review note: $($record.id)"
    Require (@($record.reference_passages).Count -gt 0) "Missing source or context: $($record.id)"
    if ($record.eligible_for_evaluation) {
        Require ($record.review_status -eq 'READY') "Scorable record is not ready: $($record.id)"
        Require ($record.label -in @('SUPPORTS', 'REFUTES')) "NEI scoring requires a separate reviewed protocol: $($record.id)"
    } else {
        Require ($record.review_status -in @('CONTEXT_ONLY', 'LABEL_REVIEW_REQUIRED', 'ENTITY_REVIEW_REQUIRED')) "Unknown review status: $($record.id)"
    }
    foreach ($passage in $record.reference_passages) {
        Require (-not [string]::IsNullOrWhiteSpace($passage.text)) "Empty reference text: $($record.id)"
        Require ($passage.text_kind -eq 'project_authored_summary') "Undocumented text format: $($record.id)"
        $uri = [uri]$passage.source_url
        Require ($uri.IsAbsoluteUri -and $uri.Scheme -eq 'https' -and $uri.Host -eq 'en.wikipedia.org') "Invalid source URL: $($record.id)"
        Require ($passage.revision_id -gt 0 -and $uri.Query -match ('(?:^|[?&])oldid=' + $passage.revision_id + '(?:&|$)')) "Source URL does not pin its revision: $($record.id)"
        Require (-not [string]::IsNullOrWhiteSpace($passage.revision_timestamp)) "Missing revision timestamp: $($record.id)"
        Require (-not [string]::IsNullOrWhiteSpace($passage.retrieved_at_utc)) "Missing collection timestamp: $($record.id)"
        Require ($passage.quote_verified_at_collection -eq $true) "Source quotes were not checked: $($record.id)"
        Require (@($passage.source_quotes).Count -gt 0) "Missing traceable source excerpt: $($record.id)"
        $wordCount = 0
        foreach ($quote in $passage.source_quotes) {
            Require (-not [string]::IsNullOrWhiteSpace($quote)) "Blank source quote: $($record.id)"
            $wordCount += ($quote.Trim() -split '\s+').Count
        }
        Require ($wordCount -le 25) "Source quote is too long: $($record.id)"
        $expectedRole = if ($record.eligible_for_evaluation) { 'verification_evidence' } else { 'context_only' }
        Require ($passage.role -eq $expectedRole) "Passage role conflicts with scoring eligibility: $($record.id)"
    }
}

$ready = @($records | Where-Object eligible_for_evaluation)
Require ($manifest.record_count -eq $records.Count) 'Manifest record count mismatch.'
Require ($manifest.ready_count -eq $ready.Count) 'Manifest ready count mismatch.'
Require ($manifest.review_required_count -eq ($records.Count - $ready.Count)) 'Manifest review count mismatch.'
Write-Output "Validated $($records.Count) original records: $($ready.Count) ready and $($records.Count - $ready.Count) awaiting review."
Write-Output 'Claims, labels, original evidence annotations, source revision links, and file checksums are preserved.'
