<#
.SYNOPSIS
  產生隨機的 release keystore，並逐一印出要存進 GitHub 的 4 個 secret。

.DESCRIPTION
  產生 release.jks（alias 為 tls），密碼隨機，然後依序印出 4 個值，
  讓你貼到 GitHub > Settings > Secrets and variables > Actions。
  密碼不會寫進任何檔案。結束時 release.jks 會刪除、畫面會清除
  （中途按 Ctrl+C 也會刪除）。

  Secrets：KEYSTORE_BASE64、KEYSTORE_PASSWORD、KEY_ALIAS、KEY_PASSWORD

  執行：powershell -ExecutionPolicy Bypass -File tools\new-keystore.ps1
  需要 keytool（任一 JDK），在 PATH 或 JAVA_HOME 底下都可以。

.PARAMETER Keep
  保留 release.jks。預設會刪除（沒有密碼的 jks 沒有用，而密碼不會存在任何地方）。

.PARAMETER OutDir
  release.jks 的存放資料夾。預設在使用者資料夾底下（repo 之外）。
#>
param(
    [string]$OutDir = (Join-Path $env:USERPROFILE "tls-keystore"),
    [switch]$Keep
)

$ErrorActionPreference = "Stop"

# 找 keytool：先找 PATH，再找 JAVA_HOME
$keytool = (Get-Command keytool -ErrorAction SilentlyContinue).Source
if (-not $keytool -and $env:JAVA_HOME) {
    $cand = Join-Path $env:JAVA_HOME "bin\keytool.exe"
    if (Test-Path $cand) { $keytool = $cand }
}
if (-not $keytool) {
    throw "找不到 keytool。請安裝 JDK 17 以上，或設定 JAVA_HOME。"
}

$jks = Join-Path $OutDir "release.jks"
if (Test-Path $jks) { throw "$jks 已存在，為避免覆蓋而中止。請先移走或刪除它。" }
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

function New-RandomHex([int]$bytes) {
    $b = New-Object byte[] $bytes
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($b) } finally { $rng.Dispose() }
    -join ($b | ForEach-Object { $_.ToString("x2") })
}

# PKCS12（JDK 17 預設格式）規定金鑰密碼必須等於儲存庫密碼，所以只產生一組。
$storePw = New-RandomHex 24
$keyPw   = $storePw

try {
    # 密碼用環境變數交給 keytool，不放在命令列
    $env:TLS_STOREPW = $storePw
    $prevEap = $ErrorActionPreference
    $ErrorActionPreference = "Continue"   # Windows PowerShell 5.1 會把原生程式的 stderr 當成錯誤
    try {
        & $keytool -genkeypair -keystore $jks -alias tls -keyalg RSA -keysize 2048 -validity 10000 `
            -dname "CN=LibraryFinder" -storepass:env TLS_STOREPW 2>&1 | Out-Null
        if ($LASTEXITCODE -ne 0 -or -not (Test-Path $jks)) { throw "keytool 執行失敗。" }

        Write-Host "已產生金鑰：$jks"
        Write-Host "憑證指紋（請記下來，之後 Release 驗簽會印出同一個）："
        & $keytool -list -v -keystore $jks -alias tls -storepass:env TLS_STOREPW 2>$null | Select-String "SHA256:"
    } finally {
        $ErrorActionPreference = $prevEap
        Remove-Item Env:TLS_STOREPW -ErrorAction SilentlyContinue
    }

    $b64 = [Convert]::ToBase64String([IO.File]::ReadAllBytes($jks))

    $steps = @(
        @{ Name = "KEYSTORE_BASE64";   Value = $b64 },
        @{ Name = "KEYSTORE_PASSWORD"; Value = $storePw },
        @{ Name = "KEY_ALIAS";         Value = "tls" },
        @{ Name = "KEY_PASSWORD";      Value = $keyPw }   # 和 KEYSTORE_PASSWORD 同一個值（PKCS12 規定）
    )

    Write-Host ""
    Write-Host "GitHub 網頁：repo > Settings > Secrets and variables > Actions > New repository secret"
    Write-Host "下面會依序印出 4 個 secret。每一個：Name 欄填名稱、Secret 欄填值、按 Add secret，再回來按 Enter 看下一個。"
    foreach ($s in $steps) {
        Write-Host ""
        Write-Host "Name  : $($s.Name)"
        Write-Host "Secret: $($s.Value)"
        [void](Read-Host "存好之後按 Enter 繼續")
    }
    Clear-Host
    Write-Host "完成，畫面已清除。"
} finally {
    if ($Keep) {
        if (Test-Path $jks) { Write-Host "已保留 $jks（沒有密碼就沒有用，GitHub 也無法再顯示密碼）。" }
    } else {
        if (Test-Path $jks) { Remove-Item -LiteralPath $jks -Force }
        if ((Test-Path $OutDir) -and -not (Get-ChildItem -LiteralPath $OutDir -Force)) {
            Remove-Item -LiteralPath $OutDir -Force
        }
        Write-Host "已刪除 release.jks，電腦上不留任何檔案；金鑰現在只存在 GitHub secrets。"
    }
}
