param(
    [switch]$ResetDb
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Push-Location $root

try {
    # Nạp tùy chọn từ .env cục bộ nếu có (cho phép bật Gmail SMTP, Google Maps hoặc tài khoản QR riêng mà không sửa script)
    $dotenvPath = Join-Path $root '.env'
    if (Test-Path $dotenvPath) {
        Get-Content $dotenvPath | ForEach-Object {
            $line = $_.Trim()
            if (-not $line -or $line.StartsWith('#')) { return }
            $idx = $line.IndexOf('=')
            if ($idx -le 0) { return }
            $key = $line.Substring(0, $idx).Trim()
            $val = $line.Substring($idx + 1).Trim().Trim('"')
            if ($key -and -not [Environment]::GetEnvironmentVariable($key, 'Process')) {
                [Environment]::SetEnvironmentVariable($key, $val, 'Process')
            }
        }
    }

    if ($ResetDb) {
        Write-Host 'Đang xóa volume cũ để khởi tạo lại database demo sạch...' -ForegroundColor Yellow
        docker compose down --volumes --remove-orphans
        if ($LASTEXITCODE -ne 0) { throw 'Không thể dừng/xóa Docker Compose cũ.' }
    }

    if (-not $env:DEMO_ADMIN_PASSWORD) { $env:DEMO_ADMIN_PASSWORD = 'AdminDemo@2027' }
    if (-not $env:DEMO_CUSTOMER_A_PASSWORD) { $env:DEMO_CUSTOMER_A_PASSWORD = 'CustomerA@2027' }
    if (-not $env:DEMO_CUSTOMER_B_PASSWORD) { $env:DEMO_CUSTOMER_B_PASSWORD = 'CustomerB@2027' }
    if (-not $env:DELIVERY_PROVIDER) { $env:DELIVERY_PROVIDER = 'FIXTURE' }
    if (-not $env:VITE_REAL_MODULES) {
        $env:VITE_REAL_MODULES = 'auth,user,catalog,cart,voucher,checkout,order,review,payment,inventory'
    }
    $env:SPRING_PROFILES_ACTIVE = 'dev,demo'

    $mailStatus = if ($env:MAIL_ENABLED) { $env:MAIL_ENABLED } else { 'false' }
    Write-Host "Đang dựng Docker Compose (10 module thật + profile dev,demo, DELIVERY_PROVIDER=$env:DELIVERY_PROVIDER, MAIL_ENABLED=$mailStatus)..." -ForegroundColor Cyan
    docker compose up -d --build --wait --wait-timeout 300
    if ($LASTEXITCODE -ne 0) { throw 'Docker Compose khởi động thất bại.' }

    $webPort = if ($env:LAPTOP_WEB_PORT) { $env:LAPTOP_WEB_PORT } else { '5173' }
    $apiPort = if ($env:LAPTOP_API_PORT) { $env:LAPTOP_API_PORT } else { '8080' }

    Write-Host ''
    Write-Host '=== Laptop Store Demo Đã Sẵn Sàng ===' -ForegroundColor Green
    Write-Host "Cửa hàng (Frontend):  http://127.0.0.1:$webPort"
    Write-Host "Quản trị (Admin):     http://127.0.0.1:$webPort/admin"
    Write-Host "Swagger / OpenAPI:    http://127.0.0.1:$apiPort/swagger-ui/index.html"
    Write-Host ''
    Write-Host 'Tài khoản demo (tự động nạp idempotent trong profile dev,demo):' -ForegroundColor Cyan
    Write-Host '  ADMIN:      admin@example.test'
    Write-Host '  CUSTOMER A: customer-a@example.test'
    Write-Host '  CUSTOMER B: customer-b@example.test'
    Write-Host 'Dữ liệu sẵn có: 6 mẫu laptop (14 SKU, A15-8 hết hàng, A15-32 còn 1 máy), lô DEMO-INIT-01, voucher LAP300.'
    Write-Host 'Để bật Gmail OTP, Google Maps thật hoặc tài khoản QR riêng, cấu hình trong .env cục bộ theo .env.example.'
}
finally {
    Pop-Location
}
