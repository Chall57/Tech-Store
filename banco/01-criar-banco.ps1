param(
    [ValidateRange(1, 65535)][int]$Porta = 5432,
    [string]$Usuario = 'postgres',
    [ValidatePattern('^[A-Za-z][A-Za-z0-9_]{0,62}$')][string]$Banco = 'Tech_store'
)

$ErrorActionPreference = 'Stop'
$createdb = Get-Command createdb -CommandType Application -ErrorAction Stop
& $createdb.Source --host=127.0.0.1 --port=$Porta --username=$Usuario --encoding=UTF8 --template=template0 $Banco
if ($LASTEXITCODE -ne 0) { throw "Não foi possível criar $Banco. Confira o serviço, o usuário e se o banco já existe." }
Write-Output "Banco $Banco criado. Inicie o backend para aplicar as migrações Flyway."
