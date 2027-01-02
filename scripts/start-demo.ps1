param(
    [switch]$ResetDb
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Push-Location $root

try {
    if ($ResetDb) {
        Write-Host 'Đang xóa volume cũ để khởi tạo lại database demo sạch...' -ForegroundColor Yellow
        docker compose down --volumes --remove-orphans
        if ($LASTEXITCODE -ne 0) { throw 'Không thể dừng/xóa Docker Compose cũ.' }
    }

    if (-not $env:DEMO_ADMIN_PASSWORD) { $env:DEMO_ADMIN_PASSWORD = 'AdminDemo@2027' }
    if (-not $env:DEMO_CUSTOMER_A_PASSWORD) { $env:DEMO_CUSTOMER_A_PASSWORD = 'CustomerA@2027' }
    if (-not $env:DEMO_CUSTOMER_B_PASSWORD) { $env:DEMO_CUSTOMER_B_PASSWORD = 'CustomerB@2027' }

    $env:SPRING_PROFILES_ACTIVE = 'dev,demo'
    $env:DELIVERY_PROVIDER = 'FIXTURE'
    $env:VITE_REAL_MODULES = 'auth,user,catalog,cart,voucher,checkout,order,review,payment,inventory'

    Write-Host 'Đang dựng Docker Compose (10 module thật + profile dev,demo)...' -ForegroundColor Cyan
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
    Write-Host 'Lưu ý: Mật khẩu lấy từ biến môi trường DEMO_*_PASSWORD (hoặc mặc định local trong script này).'
}
finally {
    Pop-Location
}
