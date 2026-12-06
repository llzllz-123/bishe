param(
    [string]$ApiUrl = "http://127.0.0.1:8080/api/v1",
    [string]$WebUrl = "http://127.0.0.1:5173",
    [switch]$SkipUnit,
    [string]$Marker = ""
)

$argsList = @("C:\Users\22187\Desktop\bishe\tests\run_all_tests.py", "--api-url", $ApiUrl, "--web-url", $WebUrl)
if ($SkipUnit) { $argsList += "--skip-unit" }
if ($Marker -ne "") { $argsList += @("-m", $Marker) }

python @argsList
exit $LASTEXITCODE
