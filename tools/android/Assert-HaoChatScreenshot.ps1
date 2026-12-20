function Assert-HaoChatScreenshot {
    [CmdletBinding()]
    param([Parameter(Mandatory = $true)][string]$Path)

    $file = Get-Item -LiteralPath $Path -ErrorAction Stop
    if ($file.PSIsContainer -or $file.Length -lt 8) { throw 'CAPTURE_EMPTY: Missing or empty PNG.' }
    $signature = [byte[]]::new(8)
    $stream = $file.OpenRead()
    try {
        if ($stream.Read($signature, 0, 8) -ne 8 -or
            [BitConverter]::ToString($signature) -ne '89-50-4E-47-0D-0A-1A-0A') {
            throw 'CAPTURE_FORMAT: Expected a PNG screenshot.'
        }
        if ($file.Length -lt 20) { throw 'CAPTURE_TRUNCATED: Missing PNG end marker.' }
        $null = $stream.Seek(-12, [IO.SeekOrigin]::End)
        $end = [byte[]]::new(12)
        if ($stream.Read($end, 0, 12) -ne 12 -or
            [BitConverter]::ToString($end) -ne '00-00-00-00-49-45-4E-44-AE-42-60-82') {
            throw 'CAPTURE_TRUNCATED: Missing PNG end marker.'
        }
    } finally { $stream.Dispose() }

    Add-Type -AssemblyName System.Drawing -ErrorAction Stop
    $bitmap = [Drawing.Bitmap]::new($file.FullName)
    try {
        # An ATD can report a healthy foreground activity while screencap returns a solid frame.
        # Ignore status and system navigation bars. A varied sample is not a visual approval.
        $left = [int]($bitmap.Width * 0.04)
        $top = [int]($bitmap.Height * 0.12)
        $stepX = [Math]::Max(1, [int]($bitmap.Width / 128))
        $stepY = [Math]::Max(1, [int]($bitmap.Height / 192))
        $first = $null
        for ($y = $top; $y -lt $bitmap.Height - $top; $y += $stepY) {
            for ($x = $left; $x -lt $bitmap.Width - $left; $x += $stepX) {
                $pixel = $bitmap.GetPixel($x, $y)
                if ($pixel.A -eq 0) { continue }
                if ($null -eq $first) { $first = $pixel.ToArgb() }
                elseif ($pixel.ToArgb() -ne $first) { return }
            }
        }
        throw 'CAPTURE_UNIFORM: No visible variation in app area. Check the emulator display; never disable capture protection.'
    } finally { $bitmap.Dispose() }
}
