# Instala o actualiza Bark en tu PC. En PowerShell:
#   irm https://raw.githubusercontent.com/mesudadedillo-jpg/BARK/bark-pc/instalar.ps1 | iex
# No necesita permisos de administrador. Tu memoria, tus voces, tus claves y tus resultados no se tocan.
& {
    $ErrorActionPreference = 'Stop'
    $ProgressPreference = 'SilentlyContinue'
    $repo = 'mesudadedillo-jpg/BARK'
    $ramas = @('main', 'bark-pc')
    $solo = $env:BARK_SIN_PREGUNTAS -eq '1'
    try { [Console]::OutputEncoding = [Text.Encoding]::UTF8 } catch { }
    $env:PYTHONIOENCODING = 'utf-8'
    try { [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12 } catch { }

    function Di($t, $c = 'Gray') { Write-Host "     $t" -ForegroundColor $c }
    function Paso($t) { Write-Host ''; Write-Host "  $([char]0x2500)$([char]0x2500) " -ForegroundColor DarkCyan -NoNewline; Write-Host $t -ForegroundColor Cyan }
    function Pregunta($t, $si = $true) {
        if ($solo) { return $si }
        $r = Read-Host "     $t $(if ($si) { '(S/n)' } else { '(s/N)' })"
        if (-not $r.Trim()) { return $si }
        return $r.Trim() -match '^(s|si|sí|y|yes)$'
    }
    function Corre($exe, $argumentos) {
        # Lo que un programa escribe en su salida de errores no siempre es un error: cuenta el código con el que termina.
        $antes = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
        try { & $exe @argumentos 2>&1 | ForEach-Object { "$_" } } finally { $ErrorActionPreference = $antes }
    }

    # El logo, dibujado con medios bloques: _ abajo, ^ arriba, # entero. Va de cian a morado como el de verdad.
    $logo = @(
        '           ________'
        '       _#^^^_     ^^^#_'
        '     _^^ _##^         ^^_'
        '   _#   ###^   _######__ #_'
        '  #^   ####   #####^^^^## ^#'
        ' _#    ####                #_'
        ' # __   ### _####_ _##__    #'
        ' # ^#_      ######  ####_   #'
        ' #  ###___  ^####^   ^###   #'
        ' ^#  ^######_    __   ###  #^'
        '  #_   ^^^^^   _####   ## _#'
        '   ^#        _#####   ^^ #^'
        '     ^__  ######^^    __^'
        '       ^#___      ___#^'
        '           ^^^^^^^^'
    )
    $color = $false
    try { $color = [bool]$Host.UI.SupportsVirtualTerminal -and -not [Console]::IsOutputRedirected } catch { }
    Write-Host ''
    for ($i = 0; $i -lt $logo.Count; $i++) {
        $l = '    ' + $logo[$i].Replace('_', [string][char]0x2584).Replace('^', [string][char]0x2580).Replace('#', [string][char]0x2588)
        if ($color) { $p = $i / ($logo.Count - 1); Write-Host "$([char]27)[38;2;$([int](0 + 160 * $p));$([int](207 - 132 * $p));$([int](255 - 5 * $p))m$l$([char]27)[0m" }
        else { Write-Host $l -ForegroundColor $(if ($i -lt 9) { 'Cyan' } else { 'Magenta' }) }
    }
    Write-Host ''
    Write-Host '                B A R K' -ForegroundColor White
    Write-Host '  Asistente y editor de archivos para tu PC' -ForegroundColor Gray

    # ------------------------------------------------------------ dónde
    $destino = $env:BARK_DESTINO
    $nueva = Join-Path $env:LOCALAPPDATA 'Bark'
    if (-not $destino) {
        Paso 'Busco si ya tienes Bark…'
        $lugares = @([Environment]::GetFolderPath('Desktop'), [Environment]::GetFolderPath('MyDocuments'), (Join-Path $env:USERPROFILE 'Downloads'), (Join-Path $env:USERPROFILE 'source'), $nueva) |
            Where-Object { $_ -and (Test-Path -LiteralPath $_) } | Select-Object -Unique
        $hallados = @($lugares | ForEach-Object { Get-ChildItem -LiteralPath $_ -Filter 'iniciar_bark.pyw' -File -Force -Recurse -Depth 3 -ErrorAction SilentlyContinue } |
            Where-Object { (Test-Path -LiteralPath (Join-Path $_.DirectoryName 'nucleo')) -and -not (Test-Path -LiteralPath (Join-Path $_.DirectoryName 'SOLO_PARA_INSTALAR.txt')) } | ForEach-Object { $_.DirectoryName } | Select-Object -Unique)
        if ($hallados.Count) {
            Di 'Encontré:'
            for ($i = 0; $i -lt $hallados.Count; $i++) { Di "$($i + 1). $($hallados[$i])" 'White' }
            Di "0. Instalar uno nuevo en $nueva" 'White'
            $r = if ($solo) { '1' } else { Read-Host '     ¿Cuál actualizo? Escribe el número (1 si solo das Enter)' }
            if (-not "$r".Trim()) { $r = '1' }
            $n = 0
            if (-not [int]::TryParse("$r".Trim(), [ref]$n) -or $n -lt 0 -or $n -gt $hallados.Count) { Di 'No entendí el número. No cambié nada.' 'Yellow'; return }
            $destino = if ($n -eq 0) { $nueva } else { $hallados[$n - 1] }
        }
        else {
            $destino = $nueva
            Di "No encontré ninguno. Lo instalo en $destino"
        }
    }
    $yaEstaba = Test-Path -LiteralPath (Join-Path $destino 'iniciar_bark.pyw')

    # ------------------------------------------------------------ Python
    Paso 'Reviso Python…'
    function Prueba($exe, $antes) {
        try {
            $r = & $exe @antes -c "import sys;print(sys.executable if (3,10)<=sys.version_info[:2]<=(3,14) and sys.maxsize>2**32 else '')" 2>$null
            if ($LASTEXITCODE -eq 0 -and $r) { return "$r".Trim() }
        } catch { }
        return ''
    }
    function BuscaPython {
        $p = Join-Path $destino '.venv\Scripts\python.exe'
        if (Test-Path -LiteralPath $p) { $x = Prueba $p @(); if ($x) { return $x } }
        if (Get-Command py -ErrorAction SilentlyContinue) { foreach ($v in @('-3', '-3.13', '-3.12', '-3.11', '-3.10')) { $x = Prueba 'py' @($v); if ($x) { return $x } } }
        foreach ($c in @(Get-Command python -All -ErrorAction SilentlyContinue)) { if ($c.Source -notlike '*\WindowsApps\*') { $x = Prueba $c.Source @(); if ($x) { return $x } } }
        foreach ($d in @(Get-ChildItem (Join-Path $env:LOCALAPPDATA 'Programs\Python') -Directory -ErrorAction SilentlyContinue | Sort-Object Name -Descending)) { $x = Prueba (Join-Path $d.FullName 'python.exe') @(); if ($x) { return $x } }
        return ''
    }
    $python = BuscaPython
    if (-not $python) {
        if (-not (Get-Command winget -ErrorAction SilentlyContinue)) { Di 'Te falta Python. Instálalo desde https://www.python.org/downloads/ y vuelve a correr esto.' 'Yellow'; return }
        if (-not (Pregunta 'Te falta Python 3.12, el lenguaje en el que está hecho Bark. ¿Lo instalo? Es gratis y viene de python.org')) { Di 'Sin Python no puedo seguir. No cambié nada.' 'Yellow'; return }
        winget install -e --id Python.Python.3.12 --scope user --accept-source-agreements
        $python = BuscaPython
        if (-not $python) { Di 'Python quedó instalado, pero esta ventana todavía no lo ve. Cierra PowerShell, ábrelo otra vez y corre lo mismo.' 'Yellow'; return }
    }
    Di "Uso $python"

    # ------------------------------------------------------------ que Bark esté cerrado
    while ($true) {
        $abiertos = @(Get-CimInstance Win32_Process -Filter "Name LIKE 'python%'" -ErrorAction SilentlyContinue | Where-Object { $_.CommandLine -match 'iniciar_bark\.pyw|abrir_con_bark\.pyw|-m escritorio' })
        if (-not $abiertos.Count -or $solo) { break }
        if (-not (Pregunta 'Bark está abierto. Ciérralo (también su pastilla) y presiona Enter. ¿Sigo?')) { Di 'No cambié nada.' 'Yellow'; return }
    }

    $temporal = Join-Path ([IO.Path]::GetTempPath()) ('bark-' + [Guid]::NewGuid().ToString('N').Substring(0, 8))
    try {
        # -------------------------------------------------------- bajar
        $origen = $env:BARK_ORIGEN
        if (-not $origen) {
            Paso 'Bajo la versión más nueva…'
            $mejor = $null; $rama = ''
            foreach ($r in $ramas) {
                try { $v = Invoke-RestMethod "https://raw.githubusercontent.com/$repo/$r/version.json" -TimeoutSec 20 } catch { continue }
                if ($v.version -and (-not $mejor -or [Version]$v.version -gt [Version]$mejor.version)) { $mejor = $v; $rama = $r }
            }
            if (-not $mejor) { Di 'No pude leer la lista de versiones. Revisa tu internet e intenta otra vez. No cambié nada.' 'Yellow'; return }
            Di "Versión $($mejor.version), son unos 40 MB"
            New-Item -ItemType Directory -Path $temporal | Out-Null
            $zip = Join-Path $temporal 'bark.zip'
            Invoke-WebRequest "https://codeload.github.com/$repo/zip/refs/heads/$rama" -OutFile $zip -UseBasicParsing
            Add-Type -AssemblyName System.IO.Compression.FileSystem
            [IO.Compression.ZipFile]::ExtractToDirectory($zip, (Join-Path $temporal 'b'))
            $origen = (Get-ChildItem (Join-Path $temporal 'b') -Directory | Select-Object -First 1).FullName
        }

        # -------------------------------------------------------- poner los archivos
        Paso 'Pongo los archivos…'
        New-Item -ItemType Directory -Force -Path $destino | Out-Null
        $sale = Corre $python @('-B', (Join-Path $origen 'nucleo\instalador.py'), $origen, $destino)
        if ($LASTEXITCODE -ne 0) { $sale | ForEach-Object { Di $_ 'Yellow' }; return }
        $sale | ForEach-Object { Di $_ 'Green' }
    }
    finally { if (Test-Path -LiteralPath $temporal) { Remove-Item -LiteralPath $temporal -Recurse -Force -ErrorAction SilentlyContinue } }

    # ------------------------------------------------------------ lo que Bark usa de Python
    Paso 'Reviso lo que Bark necesita para funcionar…'
    $venv = Join-Path $destino '.venv\Scripts\python.exe'
    if (-not $yaEstaba -and -not (Test-Path -LiteralPath $venv)) {
        # Instalación nueva: todo queda dentro de su carpeta y no se mezcla con lo demás de tu PC.
        Corre $python @('-m', 'venv', (Join-Path $destino '.venv')) | Out-Null
    }
    if (Test-Path -LiteralPath $venv) { $python = $venv }
    $falta = @(Corre $python @('-c', "import importlib.util as u; print(' '.join(p for p,m in {'requests':'requests','beautifulsoup4':'bs4','PyPDF2':'PyPDF2','python-docx':'docx','pyautogui':'pyautogui','Pillow':'PIL','numpy':'numpy','sounddevice':'sounddevice','onnxruntime':'onnxruntime'}.items() if not u.find_spec(m)))"))[-1]
    $falta = @("$falta".Split(' ') | Where-Object { $_ })
    if ($falta.Count) {
        if (Pregunta "Le faltan estas piezas gratuitas de Python: $($falta -join ', '). ¿Las instalo?") {
            Di 'Tarda uno o dos minutos…'
            $sale = Corre $python (@('-m', 'pip', 'install', '--disable-pip-version-check', '--no-input', '-q') + $falta)
            if ($LASTEXITCODE -ne 0) { $sale | Select-Object -Last 6 | ForEach-Object { Di $_ 'Yellow' }; Di 'No pude instalarlas todas. Vuelve a correr esto para terminar.' 'Yellow'; return }
            Di 'Listas.' 'Green'
        }
        else { Di 'Sin ellas Bark no abre. Vuelve a correr esto cuando quieras instalarlas.' 'Yellow'; return }
    }
    else { Di 'Ya lo tiene todo.' 'Green' }

    # ------------------------------------------------------------ accesos
    Paso 'Creo sus accesos…'
    $pythonw = Join-Path (Split-Path $python) 'pythonw.exe'
    if (-not (Test-Path -LiteralPath $pythonw)) { $pythonw = $python }
    $shell = New-Object -ComObject WScript.Shell
    $icono = Join-Path $destino 'interfaz\recursos\bark.ico'
    foreach ($a in @(@('Desktop', 'Bark', 'iniciar_bark.pyw', 'Bark, tu asistente'), @('Programs', 'Bark', 'iniciar_bark.pyw', 'Bark, tu asistente'), @('Programs', 'Bark Archivos', 'abrir_con_bark.pyw', 'Abre y edita cualquier archivo'))) {
        $s = $shell.CreateShortcut((Join-Path $shell.SpecialFolders.Item($a[0]) "$($a[1]).lnk"))
        $s.TargetPath = $pythonw; $s.Arguments = "-B `"$(Join-Path $destino $a[2])`""; $s.WorkingDirectory = $destino; $s.IconLocation = "$icono,0"; $s.Description = $a[3]; $s.Save()
    }
    Di 'En el Escritorio está Bark. En Inicio también está «Bark Archivos», que abre directo el editor.' 'Green'
    if (Pregunta '¿Agrego «Abrir con Bark» al clic derecho de tus archivos? Tus programas de siempre no cambian') {
        Push-Location $destino
        try { Corre $python @('-B', '-c', 'from nucleo import enlaces; print(enlaces.activar())') | ForEach-Object { Di $_ 'Green' } } finally { Pop-Location }
    }

    # ------------------------------------------------------------ voces
    if (-not $solo) {
        Push-Location $destino
        try {
            Paso 'Voz y oído sin internet'
            & $python -B descargar_modelo.py --sin-internet
        }
        catch { Di 'Las voces no se bajaron. Puedes hacerlo después desde Herramientas, en Voz.' 'Yellow' }
        finally { Pop-Location }
    }

    Write-Host ''
    Di 'Listo. Las siguientes versiones las bajas desde Bark: Herramientas, Actualizaciones.' 'Green'
    if (-not $solo -and (Pregunta '¿Lo abro ahora?')) { Start-Process $pythonw -ArgumentList '-B', "`"$(Join-Path $destino 'iniciar_bark.pyw')`"" -WorkingDirectory $destino }
}
