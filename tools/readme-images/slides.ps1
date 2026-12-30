<#
Builds README's showcase images (docs/images/hero_*, listen_*, saved_*, translate_*, voices_*,
cards_*) from real phone screenshots: a dark slate canvas, the screenshots in phone frames,
and for the five feature slides a heading and two lines of text beside the phone.

Screenshots (1200x2608 here), twelve of them, named <lang>_<screen>.png in -Src:
  library      the shelf narrowed to one star that only public-domain books carry; taken
               right after the star is tapped, before long titles start to scroll
  playing      the reader while the voice reads (top bar folded to its pill)
  translation  the translation open, in the light theme so that both themes are seen
  saved        a book's saved speech while a few chapters are being made
  voices       a book's sheet with its voices unfolded
  cards        a book's sheet with a finger held on the cover (rainbow star)
Take them on the phone in each UI language (Settings > language) with
  adb exec-out screencap -p > en_playing.png
Only public-domain books may appear (Project Gutenberg's Alice, Moby Dick, Pride and
Prejudice and The Wizard of Oz in 2026-12): the images are public on GitHub. The status
bar is painted over here.

usage (Windows PowerShell):
  powershell -ExecutionPolicy Bypass -File tools/readme-images/slides.ps1 -Src <shots> -Out docs/images
#>
param([string]$Src, [string]$Out)
Add-Type -AssemblyName System.Drawing
$ErrorActionPreference = 'Stop'

function New-Round([float]$x, [float]$y, [float]$w, [float]$h, [float]$r) {
    $p = New-Object System.Drawing.Drawing2D.GraphicsPath
    $d = 2 * $r
    $p.AddArc($x, $y, $d, $d, 180, 90)
    $p.AddArc($x + $w - $d, $y, $d, $d, 270, 90)
    $p.AddArc($x + $w - $d, $y + $h - $d, $d, $d, 0, 90)
    $p.AddArc($x, $y + $h - $d, $d, $d, 90, 90)
    $p.CloseFigure()
    $p
}

# Real screenshot with the status bar painted over in the screen's own colour.
function Get-Screen([string]$name) {
    $img = New-Object System.Drawing.Bitmap (Join-Path $Src "$name.png")
    $c = $img.GetPixel(30, 150)
    $g = [System.Drawing.Graphics]::FromImage($img)
    $g.FillRectangle((New-Object System.Drawing.SolidBrush $c), 0, 0, $img.Width, 152)
    $g.Dispose()
    $img
}

function New-Canvas([int]$w, [int]$h) {
    $b = New-Object System.Drawing.Bitmap $w, $h
    $g = [System.Drawing.Graphics]::FromImage($b)
    $g.SmoothingMode = 'AntiAlias'
    $g.InterpolationMode = 'HighQualityBicubic'
    $g.PixelOffsetMode = 'HighQuality'
    $g.TextRenderingHint = 'AntiAliasGridFit'
    # The app's own slate blue, darker than its page so that the phones stand out.
    $rect = New-Object System.Drawing.Rectangle 0, 0, $w, $h
    $grad = New-Object System.Drawing.Drawing2D.LinearGradientBrush $rect, ([System.Drawing.Color]::FromArgb(37, 42, 52)), ([System.Drawing.Color]::FromArgb(20, 23, 29)), 90
    $g.FillRectangle($grad, $rect)
    @($b, $g)
}

function Draw-Phone($g, $img, [float]$x, [float]$y, [float]$h) {
    $bezel = $h * 0.014
    $sh = $h - 2 * $bezel
    $sw = $sh * $img.Width / $img.Height
    $w = $sw + 2 * $bezel
    $r = $w * 0.13
    # Soft shadow
    for ($i = 6; $i -ge 1; $i--) {
        $sp = New-Round ($x - $i * 3) ($y - $i * 3 + 14) ($w + $i * 6) ($h + $i * 6) ($r + $i * 3)
        $g.FillPath((New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(14, 0, 0, 0))), $sp)
    }
    $body = New-Round $x $y $w $h $r
    $g.FillPath((New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(4, 4, 5))), $body)
    $g.DrawPath((New-Object System.Drawing.Pen ([System.Drawing.Color]::FromArgb(70, 70, 74)), 2), $body)
    $screen = New-Round ($x + $bezel) ($y + $bezel) $sw $sh ($r - $bezel)
    $state = $g.Save()
    $g.SetClip($screen)
    $g.DrawImage($img, ($x + $bezel), ($y + $bezel), $sw, $sh)
    $g.Restore($state)
    $w
}

function Measure-PhoneWidth($img, [float]$h) {
    $bezel = $h * 0.014
    ($h - 2 * $bezel) * $img.Width / $img.Height + 2 * $bezel
}

foreach ($lang in 'en', 'zh') {
    if ($lang -eq 'en') { $head = 'Segoe UI Semibold'; $body = 'Segoe UI' } else { $head = 'Microsoft YaHei UI'; $body = 'Microsoft YaHei UI' }
    $lib = Get-Screen "${lang}_library"
    $play = Get-Screen "${lang}_playing"
    $tr = Get-Screen "${lang}_translation"
    $saved = Get-Screen "${lang}_saved"
    $voice = Get-Screen "${lang}_voices"
    $cards = Get-Screen "${lang}_cards"

    # Hero: three phones, the middle one forward.
    $W = 1800; $H = 1100
    $b, $g = New-Canvas $W $H
    $hs = 860; $hc = 960
    $ws = Measure-PhoneWidth $lib $hs; $wc = Measure-PhoneWidth $play $hc
    $gap = 70
    $total = $ws * 2 + $wc + $gap * 2
    $x0 = ($W - $total) / 2
    [void](Draw-Phone $g $lib $x0 (($H - $hs) / 2 + 20) $hs)
    [void](Draw-Phone $g $tr ($x0 + $ws + $wc + 2 * $gap) (($H - $hs) / 2 + 20) $hs)
    [void](Draw-Phone $g $play ($x0 + $ws + $gap) (($H - $hc) / 2) $hc)
    $b.Save((Join-Path $Out "hero_$lang.png")); $g.Dispose(); $b.Dispose()

    $slides = if ($lang -eq 'en') { @(
        @('listen', $play, 'The page follows the voice', "The paragraph being read lights up and the page`nmoves along with it. Touch the text and the voice`nwaits; let go and it carries on."),
        @('saved', $saved, 'Save chapters before you go', "Turn the next ten chapters into audio ahead of time.`nThey play without running the voice model,`nso your battery lasts longer."),
        @('translate', $tr, 'Stuck on a paragraph?', "Tap Translation. The paragraph you're on shows up`nin the other language, translated on your phone.`nEnglish to Chinese, and Chinese to English."),
        @('voices', $voice, 'A narrator for every book', "Four English voices and four Mandarin ones.`nPreview them before you pick, and each book`nremembers its own."),
        @('cards', $cards, 'Every cover is a foil card', "Slide a finger across a cover and it tilts and`ncatches the light. Seven stars, each with a foil`nof its own, filter your library too.")
    ) } else { @(
        @('listen', $play, '声音读到哪，页面就跟到哪', "正在读的这一段会亮起来，页面随着声音往下走。`n手指一碰，声音就停下来等你；松手接着读。"),
        @('saved', $saved, '出门前，先存好几章', "把接下来的 10 章提前存成声音。`n播放时不用再运行模型，更省电。"),
        @('translate', $tr, '看不懂的一段，点「译文」', "译文从播放栏里展开，全程在手机上完成。`n读英文书看中文，读中文书看英文。"),
        @('voices', $voice, '每本书，选一个声音', "中文四种，英文四种，选之前可以先试听。`n选好以后，这本书一直用它。"),
        @('cards', $cards, '每张封面都是闪卡', "手指划过封面，它会倾斜、反光。`n七种颜色的星星各有一种箔面，还能用来筛选书库。")
    ) }

    $i = 0
    foreach ($s in $slides) {
        $W = 1800; $H = 1000
        $b, $g = New-Canvas $W $H
        $ph = 880
        $pw = Measure-PhoneWidth $s[1] $ph
        $textLeft = ($i % 2 -eq 0)
        if ($textLeft) { $px = $W - 200 - $pw; $tx = 150 } else { $px = 200; $tx = 200 + $pw + 130 }
        [void](Draw-Phone $g $s[1] $px (($H - $ph) / 2) $ph)
        $fh = New-Object System.Drawing.Font $head, 64, ([System.Drawing.FontStyle]::Bold), ([System.Drawing.GraphicsUnit]::Pixel)
        $fb = New-Object System.Drawing.Font $body, 38, ([System.Drawing.FontStyle]::Regular), ([System.Drawing.GraphicsUnit]::Pixel)
        $tw = $W - $pw - 200 - 150 - 130
        $hH = $g.MeasureString($s[2], $fh, [int]$tw).Height
        $lines = $s[3] -split "`n"
        $lh = 62
        $bH = $lines.Count * $lh
        $ty = ($H - ($hH + 36 + $bH)) / 2
        $g.DrawString($s[2], $fh, (New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(236, 239, 244))), (New-Object System.Drawing.RectangleF $tx, $ty, $tw, ($hH + 10)))
        $grey = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(176, 183, 196))
        for ($k = 0; $k -lt $lines.Count; $k++) {
            $g.DrawString($lines[$k], $fb, $grey, (New-Object System.Drawing.PointF $tx, ($ty + $hH + 36 + $k * $lh)))
        }
        $b.Save((Join-Path $Out "$($s[0])_$lang.png")); $g.Dispose(); $b.Dispose()
        $i++
    }
}
