# Создание ключа подписи APK для AiKeyBot.
#
# Скрипт делает всё сам: скачивает JDK (только ради keytool), генерирует
# постоянный ключ, печатает отпечаток, собирает base64-строку и копирует её
# в буфер обмена. Пароль генерируется случайный и сохраняется в password.txt.
#
# Запуск: двойной щелчок по make-signing-key.bat (или этот файл -> «Выполнить
# с помощью PowerShell»). Печатать ничего не нужно.

$ErrorActionPreference = "Stop"
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$root = Join-Path $env:USERPROFILE "aikeybot-signing"
$jdkDir = Join-Path $env:USERPROFILE "jdk-temp"
New-Item -ItemType Directory -Force -Path $root | Out-Null
New-Item -ItemType Directory -Force -Path $jdkDir | Out-Null

Write-Host ""
Write-Host "=== AiKeyBot: ключ подписи APK ===" -ForegroundColor Cyan
Write-Host ""

# ------------------------------------------------------------------
# 1. Ищем keytool, при необходимости скачиваем JDK
# ------------------------------------------------------------------
$keytool = Get-ChildItem -Path $jdkDir, $env:USERPROFILE -Recurse -Filter keytool.exe -ErrorAction SilentlyContinue |
    Select-Object -First 1

if (-not $keytool) {
    $zip = Join-Path $jdkDir "jdk17.zip"
    if (-not (Test-Path $zip)) {
        Write-Host "Скачиваю JDK 17 (~190 МБ). Это займёт несколько минут, окно не закрывайте..." -ForegroundColor Yellow
        $ProgressPreference = "SilentlyContinue"
        Invoke-WebRequest `
            -Uri "https://api.adoptium.net/v3/binary/latest/17/ga/windows/x64/jdk/hotspot/normal/eclipse?project=jdk" `
            -OutFile $zip
    }
    $sizeMb = [math]::Round((Get-Item $zip).Length / 1MB)
    Write-Host "Архив: $sizeMb МБ. Распаковываю..." -ForegroundColor Yellow
    if ($sizeMb -lt 50) {
        throw "Архив слишком маленький ($sizeMb МБ) — скачивание не удалось. Проверьте интернет и запустите снова."
    }
    Expand-Archive -Path $zip -DestinationPath $jdkDir -Force
    $keytool = Get-ChildItem -Path $jdkDir -Recurse -Filter keytool.exe | Select-Object -First 1
}

if (-not $keytool) {
    throw "Не удалось найти keytool.exe. Скачайте JDK вручную: https://adoptium.net/temurin/releases/?version=17&os=windows&arch=x64 (zip, x64) и распакуйте в $jdkDir"
}
$keytoolPath = $keytool.FullName
Write-Host "keytool: $keytoolPath" -ForegroundColor DarkGray

# ------------------------------------------------------------------
# 2. Генерируем ключ (или используем существующий)
# ------------------------------------------------------------------
$keystore = Join-Path $root "aikeybot-release.jks"
$passwordFile = Join-Path $root "password.txt"
$alias = "aikeybot"

if (Test-Path $keystore) {
    Write-Host "Ключ уже существует: $keystore" -ForegroundColor Green
    $password = (Get-Content -Path $passwordFile -Raw -ErrorAction SilentlyContinue)
    if ([string]::IsNullOrWhiteSpace($password)) {
        throw "Ключ найден, но пароль в $passwordFile отсутствует. Восстановите пароль из менеджера паролей."
    }
    $password = $password.Trim()
} else {
    # Только строчные буквы и цифры: такой пароль не ломается при копировании.
    $chars = @()
    for ($i = 0; $i -lt 24; $i++) {
        $n = Get-Random -Minimum 0 -Maximum 36
        $chars += if ($n -lt 10) { [string]$n } else { [char](87 + $n) }  # 10..35 -> a..z
    }
    $password = -join $chars

    Write-Host "Создаю ключ (alias=$alias)..." -ForegroundColor Yellow
    & $keytoolPath -genkeypair -v -keystore $keystore -alias $alias `
        -keyalg RSA -keysize 2048 -validity 10000 -storetype jks `
        -dname "cn=aikeybot, o=aikeybot, c=ru" `
        -storepass $password -keypass $password
    if ($LASTEXITCODE -ne 0) {
        throw "keytool завершился с ошибкой (код $LASTEXITCODE)."
    }
    Set-Content -Path $passwordFile -Value $password -NoNewline -Encoding ascii
}

# ------------------------------------------------------------------
# 3. Отпечаток и base64
# ------------------------------------------------------------------
Write-Host ""
Write-Host "Отпечаток ключа:" -ForegroundColor Cyan
& $keytoolPath -list -v -keystore $keystore -alias $alias -storepass $password |
    Select-String -Pattern "SHA256:" | ForEach-Object { Write-Host "  $($_.Line.Trim())" }

$base64 = [Convert]::ToBase64String([IO.File]::ReadAllBytes($keystore))
$base64File = Join-Path $root "aikeybot-release.b64"
Set-Content -Path $base64File -Value $base64 -NoNewline -Encoding ascii
Set-Clipboard -Value $base64

Write-Host ""
Write-Host "=== ГОТОВО ===" -ForegroundColor Green
Write-Host ""
Write-Host "Добавьте в GitHub -> Settings -> Secrets and variables -> Actions:"
Write-Host ""
Write-Host "  KEYSTORE_BASE64   = уже скопировано в буфер обмена" -ForegroundColor White
Write-Host "                      (и лежит в $base64File)"
Write-Host "  KEYSTORE_PASSWORD = $password" -ForegroundColor White
Write-Host "  KEY_ALIAS         = $alias" -ForegroundColor White
Write-Host "  KEY_PASSWORD      = $password" -ForegroundColor White
Write-Host ""
Write-Host "Файлы ключа: $root" -ForegroundColor DarkGray
Write-Host "Пароль сохранён в: $passwordFile" -ForegroundColor DarkGray
Write-Host ""
Write-Host "Сохраните .jks и пароль в менеджере паролей: без них нельзя"
Write-Host "выпускать обновления. В git эти файлы не попадают."
Write-Host ""
Write-Host "Освободить место (JDK больше не нужен):"
Write-Host "  remove-item -recurse -force $jdkDir" -ForegroundColor DarkGray
Write-Host ""
