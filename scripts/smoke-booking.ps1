param([string]$GatewayUrl = $(if ($env:GATEWAY_URL) { $env:GATEWAY_URL } else { 'http://localhost:8080' }))

# Run against a disposable demo database. This script creates a test event, voucher and orders.
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Net.Http
$base = $GatewayUrl.TrimEnd('/')
$http = [System.Net.Http.HttpClient]::new()
$http.Timeout = [TimeSpan]::FromSeconds(30)

function Assert-That($Condition, [string]$Message) {
    if (-not $Condition) { throw $Message }
}

function New-ApiRequest([string]$Method, [string]$Path, [string]$Token, $Body) {
    $request = [System.Net.Http.HttpRequestMessage]::new([System.Net.Http.HttpMethod]::new($Method), "$base$Path")
    if ($Token) {
        $request.Headers.Authorization = [System.Net.Http.Headers.AuthenticationHeaderValue]::new('Bearer', $Token)
    }
    if ($null -ne $Body) {
        $json = ConvertTo-Json -InputObject $Body -Depth 8 -Compress
        $request.Content = [System.Net.Http.StringContent]::new($json, [Text.Encoding]::UTF8, 'application/json')
    }
    return $request
}

function Read-ApiResponse($Response, [int]$ExpectedStatus) {
    try {
        $raw = $Response.Content.ReadAsStringAsync().GetAwaiter().GetResult()
        Assert-That ([int]$Response.StatusCode -eq $ExpectedStatus) "Expected HTTP $ExpectedStatus, got $([int]$Response.StatusCode). $raw"
        if ($ExpectedStatus -lt 400) {
            $envelope = $raw | ConvertFrom-Json
            Assert-That $envelope.success 'Expected a successful API envelope'
            return $envelope.data
        }
    } finally {
        $Response.Dispose()
    }
}

function Invoke-Api([string]$Method, [string]$Path, [string]$Token = '', $Body = $null, [int]$ExpectedStatus = 200) {
    $request = New-ApiRequest $Method $Path $Token $Body
    try {
        $response = $http.SendAsync($request).GetAwaiter().GetResult()
        Read-ApiResponse $response $ExpectedStatus
    } finally {
        $request.Dispose()
    }
}

function New-BookingBody($TicketId, [int]$Quantity, [string]$VoucherCode = '') {
    $body = @{ bookingType = 'EVENT'; items = @(@{ refId = $TicketId; quantity = $Quantity }) }
    if ($VoucherCode) { $body.voucherCode = $VoucherCode }
    return $body
}

function Get-Remaining($TicketId) {
    $details = Invoke-Api GET "/api/public/events/$($event.slug)"
    return ($details.tickets | Where-Object { $_.id -eq $TicketId }).remaining
}

try {
    $customer = (Invoke-Api POST '/api/auth/login' -Body @{ email = 'customer@demo.vn'; password = 'User@12345' }).accessToken
    $organizer = (Invoke-Api POST '/api/auth/login' -Body @{ email = 'organizer@demo.vn'; password = 'Org@12345' }).accessToken
    $admin = (Invoke-Api POST '/api/auth/login' -Body @{ email = 'admin@demo.vn'; password = 'Admin@123' }).accessToken
    $suffix = [Guid]::NewGuid().ToString('N').Substring(0, 8)
    $startAt = [DateTime]::UtcNow.AddDays(7)
    $event = Invoke-Api POST '/api/organizer/events' $organizer @{
        title = "Booking smoke $suffix"
        category = 'music'
        description = 'Local end-to-end test fixture'
        startAt = $startAt.ToString('o')
        endAt = $startAt.AddHours(2).ToString('o')
        venueName = 'Demo venue'
        address = 'Demo address'
        city = 'Ha Noi'
        tickets = @(
            @{ name = 'Standard'; price = 200000; quota = 3; maxPerOrder = 2 },
            @{ name = 'Last seat'; price = 100000; quota = 1; maxPerOrder = 1 }
        )
    }
    Assert-That ($event.status -eq 'PENDING') 'Organizer must submit the new event for approval'
    $null = Invoke-Api PATCH "/api/admin/content/event/$($event.id)/status" $admin @{ status = 'PUBLISHED' }
    $details = Invoke-Api GET "/api/public/events/$($event.slug)"
    $standardId = ($details.tickets | Where-Object { $_.name -eq 'Standard' }).id
    $lastSeatId = ($details.tickets | Where-Object { $_.name -eq 'Last seat' }).id
    Assert-That ($standardId -and $lastSeatId) 'Expected both published ticket types'
    $review = @{ targetType = 'EVENT'; targetId = $event.id; rating = 5; comment = 'Smoke review' }
    $null = Invoke-Api POST '/api/reviews' $customer $review 403

    $voucher = Invoke-Api POST '/api/admin/vouchers' $admin @{
        code = "SMOKE$suffix"; discountType = 'FIXED'; discountValue = 25000; usageLimit = 1; validDays = 1
    }
    $booking = Invoke-Api POST '/api/bookings' $customer (New-BookingBody $standardId 2 $voucher.code)
    Assert-That ($booking.status -eq 'PENDING' -and $booking.totalAmount -eq 375000 -and $booking.itemCount -eq 1) 'Expected a pending booking with the discounted total'
    Assert-That ((Get-Remaining $standardId) -eq 1) 'Two seats should be held'

    $paymentPath = "/api/payments/$($booking.code)/pay?method=MOCK"
    $payment = Invoke-Api POST $paymentPath $customer
    Assert-That ($payment.status -eq 'SUCCESS' -and $payment.amount -eq 375000) 'Expected successful simulated payment'
    $replay = Invoke-Api POST $paymentPath $customer
    Assert-That ($replay.txnRef -eq $payment.txnRef) 'Repeated payment should return the same transaction'
    $confirmed = Invoke-Api GET "/api/bookings/$($booking.code)" $customer
    Assert-That ($confirmed.status -eq 'CONFIRMED' -and $confirmed.items[0].quantity -eq 2) 'Expected a confirmed booking with persisted line items'
    $tickets = @(Invoke-Api GET "/api/bookings/$($booking.code)/tickets" $customer)
    Assert-That ($tickets.Count -eq 1 -and $tickets[0].quantity -eq 2 -and $tickets[0].qrPngBase64) 'Expected an issued QR ticket'
    $checkin = @{ bookingCode = $booking.code; ticketId = $tickets[0].ticketId }
    $null = Invoke-Api POST '/api/organizer/checkin' $organizer $checkin
    $null = Invoke-Api POST '/api/organizer/checkin' $organizer $checkin 409
    $tickets = @(Invoke-Api GET "/api/bookings/$($booking.code)/tickets" $customer)
    Assert-That $tickets[0].checkedInAt 'Expected the check-in timestamp'
    # Paid but the event has not happened yet: still no review, and the page is told why.
    $null = Invoke-Api POST '/api/reviews' $customer $review 403
    $eligibility = Invoke-Api GET "/api/reviews/eligibility?targetType=EVENT&targetId=$($event.id)" $customer
    Assert-That (-not $eligibility.canReview -and $eligibility.reason) 'A ticket holder can review only after the event'
    $null = Invoke-Api POST "/api/bookings/$($booking.code)/cancel" $customer -ExpectedStatus 409
    $confirmed = Invoke-Api GET "/api/bookings/$($booking.code)" $customer
    Assert-That ($confirmed.status -eq 'CONFIRMED') 'A checked-in booking must stay confirmed'
    Write-Host "PASS review only after purchase and attendance, approval, booking $($booking.code), payment replay, QR, check-in and blocked cancellation"

    # Permissions: each role sees and does only its own part.
    $orgRows = @(Invoke-Api GET "/api/organizer/bookings?q=$($booking.code)" $organizer)
    Assert-That ($orgRows.Count -eq 1 -and $orgRows[0].contactName -and $orgRows[0].quantity -eq 2) 'Organizer should see the booking with buyer contact'
    $orgDetail = Invoke-Api GET "/api/organizer/bookings/$($booking.code)" $organizer
    Assert-That ($orgDetail.tickets.Count -eq 1 -and $orgDetail.tickets[0].checkedInAt) 'Organizer should see the checked-in ticket'
    $adminRows = @(Invoke-Api GET "/api/admin/bookings?q=$($booking.code)" $admin)
    Assert-That ($adminRows.Count -eq 1) 'Admin should find every booking'
    $null = Invoke-Api POST '/api/bookings' $organizer (New-BookingBody $standardId 1) 403
    $null = Invoke-Api POST '/api/bookings' $admin (New-BookingBody $standardId 1) 403
    $null = Invoke-Api GET '/api/organizer/bookings' $customer -ExpectedStatus 403
    $null = Invoke-Api GET '/api/organizer/bookings' $admin -ExpectedStatus 403
    $null = Invoke-Api GET '/api/admin/bookings' $organizer -ExpectedStatus 403
    $null = Invoke-Api POST '/api/ai/chat' '' @{ message = 'Xin chao' } 401
    Write-Host 'PASS organizer and admin booking views, customer-only buying, AI chat needs sign-in'

    $applicantEmail = "applicant$suffix@demo.vn"
    $applicant = (Invoke-Api POST '/api/auth/register' -Body @{ email = $applicantEmail; password = 'Applicant@123'; fullName = 'Smoke Applicant' }).accessToken
    $null = Invoke-Api GET '/api/organizer/events' $applicant -ExpectedStatus 403
    $request = Invoke-Api POST '/api/auth/organizer-request' $applicant @{ organizationName = "Smoke Org $suffix"; phone = '0900000000' }
    Assert-That ($request.status -eq 'PENDING') 'An application should wait for the admin'
    $null = Invoke-Api POST '/api/auth/organizer-request' $applicant @{ organizationName = 'Again'; phone = '0900000000' } 409
    $null = Invoke-Api PATCH "/api/admin/organizer-requests/$($request.id)" $admin @{ approve = $true }
    $null = Invoke-Api GET '/api/organizer/events' $applicant
    $applicantId = (Invoke-Api GET '/api/auth/me' $applicant).id
    $null = Invoke-Api PATCH "/api/admin/users/$applicantId/role" $admin @{ role = 'CUSTOMER' }
    $null = Invoke-Api GET '/api/organizer/events' $applicant -ExpectedStatus 403
    Write-Host 'PASS organizer application approved by admin, role change applies without signing in again'

    $voucherList = @(Invoke-Api GET '/api/admin/vouchers' $admin)
    Assert-That (($voucherList | Where-Object { $_.id -eq $voucher.id }).usedCount -eq 1) 'The voucher should be consumed once'
    $null = Invoke-Api POST '/api/bookings' $customer (New-BookingBody $standardId 1 $voucher.code) 409
    Assert-That ((Get-Remaining $standardId) -eq 1) 'A rejected voucher should release the held seat'
    $duplicateLines = @{ bookingType = 'EVENT'; items = @(@{ refId = $standardId; quantity = 2 }, @{ refId = $standardId; quantity = 1 }) }
    $null = Invoke-Api POST '/api/bookings' $customer $duplicateLines 409
    Assert-That ((Get-Remaining $standardId) -eq 1) 'Repeated ticket lines should respect the quantity limit'
    Write-Host 'PASS voucher limit, compensation and per-order quantity limit'

    $lastSeat = New-BookingBody $lastSeatId 1
    $first = New-ApiRequest POST '/api/bookings' $customer $lastSeat
    $second = New-ApiRequest POST '/api/bookings' $customer $lastSeat
    try {
        $firstTask = $http.SendAsync($first)
        $secondTask = $http.SendAsync($second)
        $responses = @($firstTask.GetAwaiter().GetResult(), $secondTask.GetAwaiter().GetResult())
        $accepted = @($responses | Where-Object { [int]$_.StatusCode -eq 200 })
        $rejected = @($responses | Where-Object { [int]$_.StatusCode -eq 409 })
        Assert-That ($accepted.Count -eq 1 -and $rejected.Count -eq 1) 'Exactly one concurrent request should hold the last seat'
        $winner = Read-ApiResponse $accepted[0] 200
        $null = Read-ApiResponse $rejected[0] 409
    } finally {
        $first.Dispose()
        $second.Dispose()
    }
    Assert-That ((Get-Remaining $lastSeatId) -eq 0) 'The last seat should be held'
    foreach ($attempt in 1..2) {
        $cancelled = Invoke-Api POST "/api/bookings/$($winner.code)/cancel" $customer
        Assert-That ($cancelled.status -eq 'CANCELLED') 'Expected the booking to remain cancelled'
    }
    Assert-That ((Get-Remaining $lastSeatId) -eq 1) 'Cancellation must release the seat exactly once'
    Write-Host "PASS last-seat race and repeated cancellation $($winner.code)"
} finally {
    $http.Dispose()
}
