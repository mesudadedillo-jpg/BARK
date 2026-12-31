# Un programa cualquiera, con un cuadro de texto, un botón y un código QR, para probar a Bark encima.
param($Texto, $Qr, $Salida)
Add-Type -AssemblyName System.Windows.Forms, System.Drawing
[Windows.Forms.Application]::EnableVisualStyles()
$f = New-Object Windows.Forms.Form -Property @{ Text = 'Tarea.txt - Libreta de prueba'; Width = 760; Height = 560; StartPosition = 'Manual'; Left = 30; Top = 30 }
$t = New-Object Windows.Forms.RichTextBox -Property @{ Left = 12; Top = 12; Width = 460; Height = 380; HideSelection = $false; Font = (New-Object Drawing.Font 'Segoe UI', 12) }
$t.Text = [IO.File]::ReadAllText($Texto)
$p = New-Object Windows.Forms.PictureBox -Property @{ Left = 500; Top = 12; SizeMode = 'AutoSize'; Image = [Drawing.Image]::FromFile($Qr) }
$b = New-Object Windows.Forms.Button -Property @{ Left = 12; Top = 410; Width = 160; Height = 34; Text = 'Guardar tarea' }
$b.Add_Click({ [IO.File]::WriteAllText("$Salida.boton", 'ya') })
$t.Add_TextChanged({ [IO.File]::WriteAllText($Salida, $t.Text) })
$f.Controls.AddRange(@($t, $p, $b))
$f.Add_Shown({ $f.Activate(); $t.Focus(); $t.SelectAll(); [IO.File]::WriteAllText("$Salida.hwnd", "$($f.Handle)") })
[Windows.Forms.Application]::Run($f)
