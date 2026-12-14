function Get-TestEmail([string]$Email,[string]$ExecucaoId) {
    if ($ExecucaoId) { return "cypress-$ExecucaoId-$Email" }
    return $Email
}
function Get-TestProductName([string]$Nome,[string]$ExecucaoId) {
    if ($ExecucaoId) { return "$Nome [$ExecucaoId]" }
    return $Nome
}
function Get-TestCpf([string]$Original,[string]$ExecucaoId) {
    if (-not $ExecucaoId) { return $Original }
    $algorithm=[Security.Cryptography.SHA256]::Create()
    try { $hash=$algorithm.ComputeHash([Text.Encoding]::UTF8.GetBytes("$ExecucaoId|$Original")) } finally { $algorithm.Dispose() }
    $numero=([BitConverter]::ToUInt32($hash,0)%1000000000).ToString('D9')
    for ($tamanho=9; $tamanho -le 10; $tamanho++) {
        $soma=0
        for ($n=0; $n -lt $tamanho; $n++) { $soma += [int]::Parse($numero.Substring($n,1))*($tamanho+1-$n) }
        $digito=($soma*10)%11
        if ($digito -eq 10) { $digito=0 }
        $numero += [string]$digito
    }
    return $numero
}
function Complete-TestProduct([hashtable]$Data,[string]$ApiBase,[string]$ExecucaoId) {
    $Data.alturaCm=5; $Data.larguraCm=13; $Data.profundidadeCm=30; $Data.pesoKg=1.2
    if ($Data.nome -match 'Memória|DDR') { $Data.alturaCm=3.5; $Data.larguraCm=13.5; $Data.profundidadeCm=0.8; $Data.pesoKg=0.05 }
    elseif ($Data.nome -match 'Ryzen|Processador') { $Data.alturaCm=0.6; $Data.larguraCm=4; $Data.profundidadeCm=4; $Data.pesoKg=0.05 }
    elseif ($Data.nome -match 'SSD|NVMe') { $Data.alturaCm=0.3; $Data.larguraCm=2.2; $Data.profundidadeCm=8; $Data.pesoKg=0.01 }
    elseif ($Data.nome -match 'Placa-mãe') { $Data.alturaCm=3.5; $Data.larguraCm=24.4; $Data.profundidadeCm=24.4; $Data.pesoKg=0.8 }
    $code=[Guid]::NewGuid().ToString('N').Substring(0,12)
    $Data.codigoBarras=if($ExecucaoId){"TS-CYP-$ExecucaoId-$code"}else{"TS-$code"}
    if ($Data.quantidade -gt 0) {
        $nomeFornecedor=if($ExecucaoId){"Fornecedor da massa $ExecucaoId"}else{'Fornecedor da massa local'}
        $lista=Invoke-RestMethod "$ApiBase/fornecedores"
        $fornecedor=$lista | Where-Object nome -eq $nomeFornecedor | Select-Object -First 1
        if (-not $fornecedor) {
            $fornecedor=Invoke-RestMethod "$ApiBase/fornecedores" -Method Post -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes((@{nome=$nomeFornecedor}|ConvertTo-Json)))
        }
        $Data.estoqueInicial=@{fornecedorId=$fornecedor.id; dataEntrada=(Get-Date -Format 'yyyy-MM-dd')}
    }
    return $Data
}
