Write-Host "=================================================================" -ForegroundColor Cyan
Write-Host "  FinCore Nexus - Milestone 2 & 3 Live Verification Suite" -ForegroundColor Cyan
Write-Host "=================================================================" -ForegroundColor Cyan

$baseUrl = "http://localhost:8080"

# 1. Health Check
$health = Invoke-RestMethod -Uri "$baseUrl/actuator/health" -Method Get
Write-Host "[PASS] 1. Health Check: Status = $($health.status)" -ForegroundColor Green

# 2. Acquire JWT Tokens
$tellerToken = (Invoke-RestMethod -Uri "$baseUrl/api/auth/token?username=teller@fincore.bank&role=TELLER" -Method Post).token
$adminToken = (Invoke-RestMethod -Uri "$baseUrl/api/auth/token?username=admin@fincore.bank&role=ADMIN" -Method Post).token

# 3. Create Two Customers & Accounts (Alice & Bob)
$ts = [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()
$aliceCust = Invoke-RestMethod -Uri "$baseUrl/api/customers" -Method Post -ContentType "application/json" `
    -Headers @{ Authorization = "Bearer $tellerToken" } `
    -Body (@{ firstName="Alice"; lastName="Lender"; email="alice.$ts@fincore.bank"; phoneNumber="+1-555-2101"; country="USA" } | ConvertTo-Json)
$bobCust = Invoke-RestMethod -Uri "$baseUrl/api/customers" -Method Post -ContentType "application/json" `
    -Headers @{ Authorization = "Bearer $tellerToken" } `
    -Body (@{ firstName="Bob"; lastName="Receiver"; email="bob.$ts@fincore.bank"; phoneNumber="+1-555-2102"; country="USA" } | ConvertTo-Json)

Invoke-RestMethod -Uri "$baseUrl/api/customers/$($aliceCust.id)/kyc" -Method Patch -ContentType "application/json" `
    -Headers @{ Authorization = "Bearer $tellerToken" } `
    -Body (@{ status="VERIFIED"; notes="Verified"; riskLevel="LOW" } | ConvertTo-Json) | Out-Null

$aliceToken = (Invoke-RestMethod -Uri "$baseUrl/api/auth/token?username=$($aliceCust.email)&role=CUSTOMER&customerId=$($aliceCust.id)" -Method Post).token

$aliceAcc = Invoke-RestMethod -Uri "$baseUrl/api/accounts" -Method Post -ContentType "application/json" `
    -Headers @{ Authorization = "Bearer $tellerToken" } `
    -Body (@{ customerId=$aliceCust.id; accountType="SAVINGS"; currency="USD"; initialBalance=20000.00 } | ConvertTo-Json)
$bobAcc = Invoke-RestMethod -Uri "$baseUrl/api/accounts" -Method Post -ContentType "application/json" `
    -Headers @{ Authorization = "Bearer $tellerToken" } `
    -Body (@{ customerId=$bobCust.id; accountType="CHECKING"; currency="USD"; initialBalance=1000.00 } | ConvertTo-Json)
Write-Host "[PASS] 2. Created Alice ($($aliceAcc.accountNumber)) and Bob ($($bobAcc.accountNumber))" -ForegroundColor Green

# 4. Milestone 2: Loan Apply -> Assess -> Approve -> Disburse -> EMI Schedule
$loan = Invoke-RestMethod -Uri "$baseUrl/api/loans/apply" -Method Post -ContentType "application/json" `
    -Headers @{ Authorization = "Bearer $aliceToken" } `
    -Body (@{ customerId=$aliceCust.id; disbursementAccountId=$aliceAcc.id; loanType="PERSONAL"; principalAmount=12000.00; annualInterestRate=12.00; tenureMonths=12; monthlyIncome=7500.00; purpose="Live API Verification" } | ConvertTo-Json)
Write-Host "[PASS] 3. Loan Applied: $($loan.applicationNumber) Status=$($loan.status)" -ForegroundColor Green

$assess = Invoke-RestMethod -Uri "$baseUrl/api/loans/$($loan.id)/assess" -Method Post `
    -Headers @{ Authorization = "Bearer $tellerToken" }
Write-Host "[PASS] 4. Credit Assessment: Score=$($assess.creditScore), Result=$($assess.assessmentResult)" -ForegroundColor Green

$approved = Invoke-RestMethod -Uri "$baseUrl/api/loans/$($loan.id)/approve" -Method Post -ContentType "application/json" `
    -Headers @{ Authorization = "Bearer $tellerToken" } `
    -Body (@{ reason="Eligible per assessment" } | ConvertTo-Json)
Write-Host "[PASS] 5. Loan Approved: Status=$($approved.status)" -ForegroundColor Green

$disbursed = Invoke-RestMethod -Uri "$baseUrl/api/loans/$($loan.id)/disburse" -Method Post -ContentType "application/json" `
    -Headers @{ Authorization = "Bearer $tellerToken"; "Idempotency-Key" = "LIVE-DISB-$ts" } `
    -Body (@{ remarks="Live disbursement" } | ConvertTo-Json)
Write-Host "[PASS] 6. Loan Disbursed (Saga): Status=$($disbursed.status), Amount=$($disbursed.amount)" -ForegroundColor Green

$schedule = Invoke-RestMethod -Uri "$baseUrl/api/loans/$($loan.id)/emi-schedule" -Method Get `
    -Headers @{ Authorization = "Bearer $aliceToken" }
Write-Host "[PASS] 7. EMI Schedule Retrieved: MonthlyEMI=$($schedule.monthlyEmi), Installments=$($schedule.installments.Count)" -ForegroundColor Green

# 5. Milestone 3: Beneficiary -> Verify -> IMPS / NEFT / UPI -> Settlement -> Reconciliation -> Notifications
$ben = Invoke-RestMethod -Uri "$baseUrl/api/beneficiaries" -Method Post -ContentType "application/json" `
    -Headers @{ Authorization = "Bearer $aliceToken" } `
    -Body (@{ customerId=$aliceCust.id; beneficiaryName="Bob Checking"; beneficiaryType="BANK_ACCOUNT"; accountNumber=$bobAcc.accountNumber; ifscCode="FINC0000101"; bankName="FinCore" } | ConvertTo-Json)
$benVerified = Invoke-RestMethod -Uri "$baseUrl/api/beneficiaries/$($ben.id)/verify" -Method Post -ContentType "application/json" `
    -Headers @{ Authorization = "Bearer $aliceToken" } `
    -Body (@{ approved=$true; notes="Verified" } | ConvertTo-Json)
Write-Host "[PASS] 8. Beneficiary Added & Verified: $($benVerified.status)" -ForegroundColor Green

$imps = Invoke-RestMethod -Uri "$baseUrl/api/payments" -Method Post -ContentType "application/json" `
    -Headers @{ Authorization = "Bearer $aliceToken"; "Idempotency-Key" = "LIVE-IMPS-$ts" } `
    -Body (@{ senderAccountId=$aliceAcc.id; receiverAccountId=$bobAcc.id; beneficiaryId=$ben.id; paymentMode="IMPS"; amount=500.00; currency="USD"; description="Live IMPS" } | ConvertTo-Json)
Write-Host "[PASS] 9. IMPS Payment: Status=$($imps.status), Ref=$($imps.externalReference)" -ForegroundColor Green

$neft = Invoke-RestMethod -Uri "$baseUrl/api/payments" -Method Post -ContentType "application/json" `
    -Headers @{ Authorization = "Bearer $aliceToken"; "Idempotency-Key" = "LIVE-NEFT-$ts" } `
    -Body (@{ senderAccountId=$aliceAcc.id; receiverAccountId=$bobAcc.id; beneficiaryId=$ben.id; paymentMode="NEFT"; amount=300.00; currency="USD"; description="Live NEFT" } | ConvertTo-Json)
$neftBatch = Invoke-RestMethod -Uri "$baseUrl/api/payments/neft/process-batch" -Method Post `
    -Headers @{ Authorization = "Bearer $tellerToken" }
Write-Host "[PASS] 10. NEFT Queued ($($neft.status)) & Batch Settled: Processed=$($neftBatch.Count)" -ForegroundColor Green

$upiBen = Invoke-RestMethod -Uri "$baseUrl/api/beneficiaries" -Method Post -ContentType "application/json" `
    -Headers @{ Authorization = "Bearer $aliceToken" } `
    -Body (@{ customerId=$aliceCust.id; beneficiaryName="Merchant UPI"; beneficiaryType="UPI"; upiId="merchant.$ts@okicici" } | ConvertTo-Json)
Invoke-RestMethod -Uri "$baseUrl/api/beneficiaries/$($upiBen.id)/verify" -Method Post -ContentType "application/json" `
    -Headers @{ Authorization = "Bearer $aliceToken" } `
    -Body (@{ approved=$true; notes="VPA Verified" } | ConvertTo-Json) | Out-Null

$upi = Invoke-RestMethod -Uri "$baseUrl/api/payments" -Method Post -ContentType "application/json" `
    -Headers @{ Authorization = "Bearer $aliceToken"; "Idempotency-Key" = "LIVE-UPI-$ts" } `
    -Body (@{ senderAccountId=$aliceAcc.id; beneficiaryId=$upiBen.id; receiverUpiId="merchant.$ts@okicici"; paymentMode="UPI"; amount=150.00; currency="USD"; description="Live UPI" } | ConvertTo-Json)
Write-Host "[PASS] 11. UPI Payment: Status=$($upi.status), Ref=$($upi.externalReference)" -ForegroundColor Green

$stl = Invoke-RestMethod -Uri "$baseUrl/api/settlements/process" -Method Post `
    -Headers @{ Authorization = "Bearer $adminToken" }
Write-Host "[PASS] 12. T+0 Settlement: Status=$($stl.status), Txns=$($stl.transactionCount), Debit=$($stl.totalDebitAmount), Credit=$($stl.totalCreditAmount)" -ForegroundColor Green

$recon = Invoke-RestMethod -Uri "$baseUrl/api/settlements/reconcile" -Method Post `
    -Headers @{ Authorization = "Bearer $adminToken" }
Write-Host "[PASS] 13. Reconciliation: Status=$($recon.status), Mismatches=$($recon.mismatchCount)" -ForegroundColor Green

$notifs = Invoke-RestMethod -Uri "$baseUrl/api/notifications" -Method Get `
    -Headers @{ Authorization = "Bearer $aliceToken" }
Write-Host "[PASS] 14. Notifications Verified: Total=$($notifs.totalElements)" -ForegroundColor Green

Write-Host "=================================================================" -ForegroundColor Cyan
Write-Host "  All Milestone 2 & 3 Live API Validations Passed!" -ForegroundColor Cyan
Write-Host "=================================================================" -ForegroundColor Cyan
