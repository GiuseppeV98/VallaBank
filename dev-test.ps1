$ErrorActionPreference = "Stop"

$root = $PSScriptRoot
$infra = Join-Path $root "infrastructure"
$backend = Join-Path $root "backend"
$envFile = Join-Path $infra ".env"
$composeFile = Join-Path $infra "compose.yaml"

Write-Host ""
Write-Host "=== VallaBank Automated Tests ==="
Write-Host ""

# --------------------------------------------------
# 1. Controllo Docker e configurazione
# --------------------------------------------------

Write-Host "[1/5] Controllo Docker e configurazione..."

docker info *> $null

if ($LASTEXITCODE -ne 0) {
    throw "Docker non disponibile. Avvia Docker Desktop."
}

if (-not (Test-Path $envFile)) {
    throw "File infrastructure/.env non trovato."
}

if (-not (Test-Path $composeFile)) {
    throw "File infrastructure/compose.yaml non trovato."
}

Write-Host "Configurazione disponibile."

# --------------------------------------------------
# 2. Generazione credenziali temporanee
# --------------------------------------------------

Write-Host "[2/5] Generazione credenziali temporanee..."

$previousPassword = [Environment]::GetEnvironmentVariable(
    "VALLABANK_TEST_DB_PASSWORD",
    "Process"
)

$randomBytes = New-Object byte[] 32

$randomGenerator = [System.Security.Cryptography.RandomNumberGenerator]::Create()

try {
    $randomGenerator.GetBytes($randomBytes)
}
finally {
    $randomGenerator.Dispose()
}

$env:VALLABANK_TEST_DB_PASSWORD = [Convert]::ToBase64String(
    $randomBytes
)

[Array]::Clear($randomBytes, 0, $randomBytes.Length)

Write-Host "Credenziali temporanee generate."

$testContainerRequested = $false

try {

    # --------------------------------------------------
    # 3. Avvio del database isolato
    # --------------------------------------------------

    Write-Host "[3/5] Avvio database di testing..."

    $testContainerRequested = $true

    docker compose `
        --env-file $envFile `
        -f $composeFile `
        up -d `
        --force-recreate `
        --wait `
        --wait-timeout 120 `
        postgres-test

    if ($LASTEXITCODE -ne 0) {
        throw "Impossibile avviare PostgreSQL per i test."
    }

    Write-Host "Database di testing disponibile."
    Write-Host "Database: vallabank_test"
    Write-Host "Porta: 5433"

    # --------------------------------------------------
    # 4. Esecuzione suite Maven
    # --------------------------------------------------

    Write-Host ""
    Write-Host "[4/5] Esecuzione test automatizzati..."
    Write-Host ""

    Push-Location $backend

    try {
        mvn clean test

        if ($LASTEXITCODE -ne 0) {
            throw "Uno o piu test non sono stati superati."
        }
    }
    finally {
        Pop-Location
    }

    Write-Host ""
    Write-Host "Suite Maven completata con successo."
}
finally {

    # --------------------------------------------------
    # 5. Arresto database di testing e pulizia
    # --------------------------------------------------

    Write-Host ""
    Write-Host "[5/5] Pulizia ambiente di testing..."

    try {
        if ($testContainerRequested) {

            docker compose `
                --env-file $envFile `
                -f $composeFile `
                --profile test `
                stop postgres-test

            if ($LASTEXITCODE -ne 0) {
                Write-Warning "Arresto database di testing non riuscito."
            }
        }
    }
    finally {
        [Environment]::SetEnvironmentVariable(
            "VALLABANK_TEST_DB_PASSWORD",
            $previousPassword,
            "Process"
        )
    }

    Write-Host "Variabile temporanea ripristinata."
    Write-Host "Database di sviluppo non modificato."
}