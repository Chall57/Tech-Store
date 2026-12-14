$ErrorActionPreference = 'Stop'

# Prioriza JAVA_HOME e o JDK 25 instalado.
if ($env:JAVA_HOME) {
    $executavel = Join-Path $env:JAVA_HOME 'bin/java.exe'
    if (Test-Path -LiteralPath $executavel -PathType Leaf) { return $executavel }
    throw 'JAVA_HOME não aponta para um JDK válido. Configure o JDK 25 antes de preparar os dados.'
}

if ($env:ProgramFiles) {
    $raiz = Join-Path $env:ProgramFiles 'Java'
    if (Test-Path -LiteralPath $raiz) {
        foreach ($jdk in (Get-ChildItem -LiteralPath $raiz -Directory -Filter 'jdk-25*' | Sort-Object LastWriteTime -Descending)) {
            $executavel = Join-Path $jdk.FullName 'bin/java.exe'
            if (Test-Path -LiteralPath $executavel -PathType Leaf) { return $executavel }
        }
    }
}

$comando = Get-Command java -ErrorAction SilentlyContinue
if ($comando -and $comando.Source -notmatch '[\\/]Oracle[\\/]Java[\\/]javapath[\\/]') { return $comando.Source }
throw 'JDK 25 não encontrado. Configure JAVA_HOME e adicione sua pasta bin ao PATH.'
