# The full checklist pass for PiePlayer on the Android 16 emulator. Dot-source dev.ps1 first.
function Title { ((Ui-Texts) -split ' \| ')[1] }
function Times { ((((Ui-Texts) -split ' \| ') | Where-Object { $_ -match '^\d+:\d\d(:\d\d)?$' }) -join ' / ') }
function Start-Times { ((Logcat-App 4 | Where-Object { $_ -match 'after' } | ForEach-Object { ($_ -replace '^.*PieEngine: ', '') -replace ': .*$', '' }) -join ' ; ') }
function Pick-Once { if (-not (Ui-Find "Open with PiePlayer")) { if (Ui-Find "PiePlayer") { Ui-Tap "PiePlayer" | Out-Null; Start-Sleep 1 } }; if (Ui-Find "Just once") { Ui-Tap "Just once" | Out-Null } }

function Part1 {   # items 1, 2, 3
    Sh input keyevent 3 | Out-Null
    A uninstall $Pkg | Out-Null; Install-App "release"; A logcat -c
    Sh cmd media_session volume --stream 3 --set 6 | Out-Null
    Launch-App; Start-Sleep -Seconds 3; Shot "01a-first-start-permission" | Out-Null; "1a: " + (Ui-Texts)
    Ui-Tap "Allow" | Out-Null; Start-Sleep -Seconds 2; "1b: " + (Ui-Texts); Ui-Tap "Allow all" | Out-Null; Start-Sleep -Seconds 4
    Shot "01b-library-after-permission" | Out-Null; "1c: " + (Ui-Texts)
    Ui-Tap "Tests" | Out-Null; Start-Sleep -Seconds 8; Shot "02a-folder-list-thumbnails" | Out-Null
    Ui-Tap "Sort" | Out-Null; Start-Sleep -Seconds 1; Ui-Tap "Size" | Out-Null; Start-Sleep -Seconds 1; Ui-Tap "Sort" | Out-Null; Start-Sleep -Seconds 1; Ui-Tap "Ascending" | Out-Null; Start-Sleep -Milliseconds 600; Shot "02b-sort-by-size" | Out-Null; Sh input keyevent 4; Start-Sleep -Milliseconds 600
    "2b largest first: " + ((((Ui-Texts) -split ' \| ') | Where-Object { $_ -match '\.\w{2,4}$' } | Select-Object -First 5) -join ', ')
    Ui-Tap "Sort" | Out-Null; Start-Sleep -Seconds 1; Ui-Tap "Name" | Out-Null; Start-Sleep -Seconds 1; Ui-Tap "Sort" | Out-Null; Start-Sleep -Seconds 1; Ui-Tap "Descending" | Out-Null; Start-Sleep -Milliseconds 600; Sh input keyevent 4; Start-Sleep -Milliseconds 600
    Ui-Tap "Search" | Out-Null; Start-Sleep -Seconds 1; Sh input text "mkv"; Start-Sleep -Seconds 2; Shot "02c-search" | Out-Null
    "2c search mkv: " + ((((Ui-Texts) -split ' \| ') | Where-Object { $_ -match '\.\w{2,4}$' }) -join ', ')
    Sh input keyevent 4; Start-Sleep -Milliseconds 500; Sh input keyevent 4; Start-Sleep -Milliseconds 500; Sh input keyevent 4; Start-Sleep -Milliseconds 500
    Sh am start -a android.intent.action.VIEW -d "content://com.android.externalstorage.documents/document/primary%3AMovies%2FTests" -t vnd.android.document/directory 2>&1 | Out-Null; Start-Sleep -Seconds 3
    A logcat -c
    Ui-Tap "ext-subs.mp4" | Out-Null; Start-Sleep -Seconds 3; Shot "03a-open-with-from-files-app" | Out-Null; "3a: " + (Ui-Texts)
    Pick-Once
    Start-Sleep -Seconds 5; Shot "03b-opened-from-files-app" | Out-Null; "3b: " + (Session-State) + " :: " + (Start-Times)
    if (Ui-Find "Got it") { Ui-Tap "Got it" | Out-Null }
    Sh input keyevent 4; Start-Sleep -Seconds 1; Sh input keyevent 3; Start-Sleep -Seconds 1
}

function Part2 {   # items 4-9, 11, 12, 29
    Launch-App; Start-Sleep -Seconds 2
    $files = @(
        @("04-mp4", "/sdcard/Movies/Clips/Leon - type of girl you would go to war for.mp4", "video/mp4"),
        @("05-mkv-hevc", "/sdcard/Movies/Tests/hevc-10bit.mkv", "video/x-matroska"),
        @("06-avi", "/sdcard/Movies/Tests/xvid-mp3.avi", "video/avi"),
        @("07-webm", "/sdcard/Movies/Clips/[Lineage2M] Cinematic Trailer - Shadow of the Battlefield.webm", "video/webm"),
        @("08a-mov", "/sdcard/Movies/Tests/h264-aac.mov", "video/quicktime"),
        @("08b-wmv", "/sdcard/Movies/Tests/old-wmv2.wmv", "video/x-ms-wmv"),
        @("08c-mpeg", "/sdcard/Movies/Tests/old-mpeg2.mpg", "video/mpeg"),
        @("11-vertical-video", "/sdcard/Movies/Clips/1788926187788295.mp4", "video/mp4")
    )
    foreach ($f in $files) {
        A logcat -c
        $enc = [uri]::EscapeUriString($f[1]) -replace '#', '%23'
        Sh am start -a android.intent.action.VIEW -d "file://$enc" -t $f[2] -n "$Pkg/app.pieplayer.phone.ui.MainActivity" 2>&1 | Out-Null
        Start-Sleep -Seconds 5; Shot $f[0] | Out-Null
        "{0,-18} {1,-20} {2}" -f $f[0], (Session-State), (Start-Times)
    }
    Open-File "/sdcard/Movies/Tests/broken-random.mp4" "video/mp4" 2>&1 | Out-Null; Start-Sleep -Seconds 4; Shot "12-broken-file-message" | Out-Null
    "12: " + ((((Ui-Texts) -split ' \| ') | Where-Object { $_ -match "Can't|damaged|Close|Play next" }) -join ' | ')
    Ui-Tap "Close" | Out-Null; Start-Sleep -Seconds 1
    Sh am force-stop $Pkg; Launch-App; Start-Sleep -Seconds 3
    Ui-Tap "Anime" | Out-Null; Start-Sleep -Seconds 2; A logcat -c
    Ui-Tap "Mushoku" -Contains | Out-Null; Start-Sleep -Milliseconds 1200; Shot "29-picture-one-second-after-tap" | Out-Null
    Start-Sleep -Seconds 3; Shot "09a-large-file-playing" | Out-Null
    "9a: " + (Start-Times)
    Pause-Player; Sh input tap 1900 865; Start-Sleep -Milliseconds 900; Shot "09b-large-file-seek" | Out-Null
    "9b after seek: " + (Times)
    Sh input keyevent 4; Start-Sleep -Seconds 1
}

function Part3 {   # items 10, 13-18
    Open-File "/sdcard/Movies/Tests/long-2h10m-clock.mp4" "video/mp4" 2>&1 | Out-Null; Start-Sleep -Seconds 4
    Pause-Player; Sh input tap 1650 865; Start-Sleep -Milliseconds 1200; Shot "10-long-video-seek" | Out-Null
    "10: " + (Times)
    Shot "13a-controls" | Out-Null
    Play-Player; Start-Sleep -Seconds 4
    Sh "input tap 2000 400 & sleep 0.12; input tap 2000 400"; Start-Sleep -Milliseconds 250; Shot "13b-double-tap-skip" | Out-Null
    Start-Sleep -Seconds 2
    $job = Start-Job { param($adb, $dev) & $adb -s $dev shell input swipe 700 540 1500 540 4000 } -ArgumentList $Adb, $Dev
    Start-Sleep -Milliseconds 3000; Shot "14a-swipe-to-seek" | Out-Null; Wait-Job $job | Out-Null; Start-Sleep -Seconds 1
    $job = Start-Job { param($adb, $dev) & $adb -s $dev shell input swipe 1900 800 1900 450 4000 } -ArgumentList $Adb, $Dev
    Start-Sleep -Milliseconds 3000; Shot "14b-swipe-volume" | Out-Null; Wait-Job $job | Out-Null; Start-Sleep -Seconds 1
    $job = Start-Job { param($adb, $dev) & $adb -s $dev shell input swipe 500 700 500 400 4000 } -ArgumentList $Adb, $Dev
    Start-Sleep -Milliseconds 3000; Shot "14c-swipe-brightness" | Out-Null; Wait-Job $job | Out-Null
    "14b volume now: " + ((Sh cmd media_session volume --stream 3 --get) | Select-Object -Last 1)
    Pause-Player; Ui-Tap "Speed" | Out-Null; Start-Sleep -Milliseconds 800; Ui-Tap "1.5x" | Out-Null; Start-Sleep -Milliseconds 500; Shot "15-speed" | Out-Null; Sh input keyevent 4; Start-Sleep -Milliseconds 500
    $t1 = ((Times) -split ' / ')[0]; Play-Player; Start-Sleep -Seconds 8; Pause-Player
    $t2 = ((Times) -split ' / ')[0]; "15: at 1.5x $t1 -> $t2 in about 8.5 s"
    Ui-Tap "Speed" | Out-Null; Start-Sleep -Milliseconds 800; Ui-Tap "1x" | Out-Null; Start-Sleep -Milliseconds 400; Sh input keyevent 4; Start-Sleep -Milliseconds 500
    Ui-Tap "Picture size" | Out-Null; Start-Sleep -Milliseconds 700; Shot "16a-picture-fill" | Out-Null
    Ui-Tap "Picture size" | Out-Null; Start-Sleep -Milliseconds 700; Shot "16b-picture-stretch" | Out-Null
    Ui-Tap "Picture size" | Out-Null; Start-Sleep -Milliseconds 700; "16 back to: " + ((((Ui-Texts) -split ' \| ') | Where-Object { $_ -in 'Fit', 'Fill', 'Stretch' }) -join '')
    Play-Player; Start-Sleep -Milliseconds 800; Pause-Player
    Ui-Tap "Lock screen" | Out-Null; Start-Sleep -Milliseconds 800; Shot "17-screen-locked" | Out-Null
    Sh input keyevent 4; Start-Sleep -Milliseconds 500; "17 still in player after Back while locked: " + [bool](Sh dumpsys activity activities | Select-String 'topResumedActivity.*MainActivity')
    Sh input tap 600 300; Start-Sleep -Milliseconds 400; Sh input tap 1200 498; Start-Sleep -Milliseconds 800; "17 unlocked: " + [bool](Ui-Find "Lock screen")
    Open-File "/sdcard/Movies/Tests/hevc-10bit.mkv" "video/x-matroska" 2>&1 | Out-Null; Start-Sleep -Seconds 3; Pause-Player
    "18 start: " + (Title); Ui-Tap "Next" | Out-Null; Start-Sleep -Seconds 3; Pause-Player; "18 after Next: " + (Title); Shot "18a-after-next" | Out-Null
    Ui-Tap "Previous" | Out-Null; Start-Sleep -Seconds 3; Pause-Player; "18 after Previous: " + (Title)
    Sh input tap 2200 865; Start-Sleep -Milliseconds 500; Play-Player; Start-Sleep -Seconds 7; Pause-Player; "18 after the clip ended by itself: " + (Title); Shot "18b-auto-next" | Out-Null
}

function Part4 {   # items 20-23 (continues on hevc-3audio-2subs, paused)
    Ui-Tap "Audio and subtitles" | Out-Null; Start-Sleep -Milliseconds 900
    Ui-Tap "English rock song" -Contains | Out-Null; Start-Sleep -Milliseconds 700; Shot "20-audio-tracks" | Out-Null
    "20: " + ((((Ui-Texts) -split ' \| ') | Select-Object -First 5) -join ' | ')
    Ui-Tap "Spanish plain" -Contains | Out-Null; Start-Sleep -Milliseconds 600; Shot "21b-subtitle-list" | Out-Null; Sh input keyevent 4; Start-Sleep -Milliseconds 500
    Sh input tap 1218 865; Start-Sleep -Milliseconds 600; Play-Player; Start-Sleep -Seconds 8; Shot "21c-subtitle-spanish" | Out-Null
    Pause-Player; Ui-Tap "Audio and subtitles" | Out-Null; Start-Sleep -Milliseconds 900; Ui-Tap "Off" | Out-Null; Start-Sleep -Milliseconds 600; Sh input keyevent 4; Start-Sleep -Milliseconds 400
    Sh input tap 1170 865; Start-Sleep -Milliseconds 600; Play-Player; Start-Sleep -Milliseconds 2800; Shot "21d-subtitle-off" | Out-Null
    Pause-Player; Ui-Tap "Audio and subtitles" | Out-Null; Start-Sleep -Milliseconds 900; Ui-Tap "English styled" -Contains | Out-Null; Start-Sleep -Milliseconds 700; Sh input keyevent 4; Start-Sleep -Milliseconds 400
    Sh input tap 1170 865; Start-Sleep -Milliseconds 600; Play-Player; Start-Sleep -Milliseconds 2600; Shot "21a-subtitle-english-styled" | Out-Null
    Pause-Player; Ui-Tap "Audio and subtitles" | Out-Null; Start-Sleep -Milliseconds 900
    Sh input swipe 2000 800 2000 300 300; Start-Sleep -Milliseconds 700
    $later = (Ui-Dump).SelectNodes('//node') | Where-Object { $_.'content-desc' -eq 'Later' } | Select-Object -Last 1
    $m = [regex]::Match($later.bounds, '\[(\d+),(\d+)\]\[(\d+),(\d+)\]'); $lx = ([int]$m.Groups[1].Value + [int]$m.Groups[3].Value) / 2; $ly = ([int]$m.Groups[2].Value + [int]$m.Groups[4].Value) / 2
    1..5 | ForEach-Object { Sh input tap $lx $ly; Start-Sleep -Milliseconds 250 }
    Shot "23-subtitle-timing" | Out-Null; "23: " + ((((Ui-Texts) -split ' \| ') | Where-Object { $_ -match ' s$' }) -join ' , ')
    $earlier = (Ui-Dump).SelectNodes('//node') | Where-Object { $_.'content-desc' -eq 'Earlier' } | Select-Object -Last 1
    $m = [regex]::Match($earlier.bounds, '\[(\d+),(\d+)\]\[(\d+),(\d+)\]'); $ex = ([int]$m.Groups[1].Value + [int]$m.Groups[3].Value) / 2; $ey = ([int]$m.Groups[2].Value + [int]$m.Groups[4].Value) / 2
    1..5 | ForEach-Object { Sh input tap $ex $ey; Start-Sleep -Milliseconds 250 }
    Sh input keyevent 4; Start-Sleep -Milliseconds 400
    Open-File "/sdcard/Movies/Tests/ext-subs.mp4" "video/mp4" 2>&1 | Out-Null; Start-Sleep -Seconds 3
    Pause-Player; Sh input tap 420 865; Start-Sleep -Milliseconds 600; Play-Player; Start-Sleep -Seconds 3; Shot "22a-subtitle-file-automatic" | Out-Null
    Pause-Player; Ui-Tap "Audio and subtitles" | Out-Null; Start-Sleep -Milliseconds 900; Ui-Tap "Open subtitle file…" | Out-Null; Start-Sleep -Seconds 3
    if (-not (Ui-Find "manual-pick.ass")) { Ui-Tap "Show roots" | Out-Null; Start-Sleep 1; Ui-Tap "Downloads" | Out-Null; Start-Sleep 2; Ui-Tap "subs" | Out-Null; Start-Sleep 2 }
    Shot "22b-pick-subtitle-file" | Out-Null; Ui-Tap "manual-pick.ass" | Out-Null; Start-Sleep -Seconds 3
    Sh input tap 420 865; Start-Sleep -Milliseconds 600; Play-Player; Start-Sleep -Seconds 4; Shot "22c-subtitle-file-picked-by-hand" | Out-Null
    Pause-Player; Sh input keyevent 4; Start-Sleep -Seconds 1
}

function Rot { $l = (Sh dumpsys window displays | Select-String 'mDisplayRotation=ROTATION_\d+' | Select-Object -First 1); if ($l) { $l.Matches[0].Value -replace 'mDisplayRotation=', '' } }

function Part5 {   # items 24-28
    Sh settings put system accelerometer_rotation 1 | Out-Null
    Open-File "/sdcard/Movies/Tests/long-2h10m-clock.mp4" "video/mp4" 2>&1 | Out-Null; Start-Sleep -Seconds 5
    "24 before: " + (Rot) + " " + (Session-State)
    A emu rotate | Out-Null; Start-Sleep -Seconds 2; A emu rotate | Out-Null; Start-Sleep -Seconds 3
    "24 after turning the phone over: " + (Rot) + " " + (Session-State); Shot "24a-rotated-by-turning-phone" | Out-Null
    A emu rotate | Out-Null; Start-Sleep -Seconds 2; A emu rotate | Out-Null; Start-Sleep -Seconds 3
    "24 turned back: " + (Rot) + " " + (Session-State)
    Pause-Player; Ui-Tap "Rotate" | Out-Null; Start-Sleep -Seconds 2; Shot "24b-rotate-button-portrait-paused" | Out-Null; "24 rotate button: " + (Screen-Size).W + " wide"
    Play-Player; Start-Sleep -Seconds 2; Pause-Player; Ui-Tap "Rotate" | Out-Null; Start-Sleep -Seconds 2; Play-Player; Start-Sleep -Seconds 1; "24 rotate button again: " + (Screen-Size).W + " wide " + (Session-State)
    Sh input keyevent 79; Start-Sleep -Seconds 1; "28 headset button: " + (Session-State); Shot "28-paused-by-headset-button" | Out-Null
    Sh input keyevent 79; Start-Sleep -Seconds 1; "28 headset button again: " + (Session-State)
    A emu gsm call 5551234 | Out-Null; Start-Sleep -Seconds 4; "25 ringing: " + (Session-State); Shot "25-incoming-call-paused" | Out-Null
    A emu gsm cancel 5551234 | Out-Null; Start-Sleep -Seconds 3; "25 after call: " + (Session-State)
    Play-Player; Start-Sleep -Seconds 2; "playing again: " + (Session-State)
    Sh input keyevent 3; Start-Sleep -Seconds 4; "26 after Home: " + (Session-State)
    Launch-App; Start-Sleep -Seconds 3; "26 back in app: " + (Session-State) + " :: " + (Times); Shot "26-back-after-home-paused" | Out-Null
    Sh am force-stop $Pkg; Start-Sleep -Seconds 1; Launch-App; Start-Sleep -Seconds 3; Shot "27a-library-shows-progress" | Out-Null
    "27 continue watching: " + ((((Ui-Texts) -split ' \| ') | Select-Object -First 9) -join ' | ')
    A logcat -c; Ui-Tap "long-2h10m-clock" | Out-Null; Start-Sleep -Milliseconds 2500; Shot "27b-resumed-after-closing-app" | Out-Null
    Pause-Player; "27 resumed at: " + (Times) + " :: " + ((Logcat-App 3 | Where-Object { $_ -match 'load' } | ForEach-Object { $_ -replace '^.*PieEngine: ', '' }) -join '')
    Sh input keyevent 4; Start-Sleep -Seconds 1
}

function Part6 {   # items 31-34 (audio)
    Sh am force-stop $Pkg; Launch-App; Start-Sleep -Seconds 3; A logcat -c
    Ui-Tap "Audio" | Out-Null; Start-Sleep -Seconds 2; Shot "31a-audio-tab" | Out-Null; "31a: " + (Ui-Texts)
    Ui-Tap "Formats" | Out-Null; Start-Sleep -Seconds 3; Shot "31b-audio-folder" | Out-Null
    "31b: " + ((((Ui-Texts) -split ' \| ') | Where-Object { $_ -match '\.\w{2,4}$' }) -join ', ')
    Ui-Tap "with-cover.mp3" | Out-Null; Start-Sleep -Seconds 4; Shot "31c-mp3-playing" | Out-Null; "31c mp3: " + (Session-State) + " :: " + (Start-Times)
    Sh input keyevent 4; Start-Sleep -Seconds 2; Shot "33a-audio-continues-with-mini-player" | Out-Null; "33 after Back: " + (Session-State)
    Ui-Tap "sample.flac" | Out-Null; Start-Sleep -Seconds 4; Shot "31d-flac-playing" | Out-Null; "31d flac: " + (Session-State) + " :: " + ((Logcat-App 2 | Where-Object { $_ -match 'after' } | ForEach-Object { ($_ -replace '^.*PieEngine: ', '') }) -join ' ; ')
    foreach ($n in 1..4) { A logcat -c; Sh input keyevent 87; Start-Sleep -Seconds 4; "31 next -> " + (Session-State) + " :: " + ((Logcat-App 2 | Where-Object { $_ -match 'after' } | ForEach-Object { ($_ -replace '^.*PieEngine: ', '') }) -join ' ; ') }
    Sh input keyevent 88; Start-Sleep -Seconds 2
    Sh input keyevent 3; Start-Sleep -Seconds 3; "33 after Home: " + (Session-State)
    Sh cmd statusbar expand-notifications; Start-Sleep -Seconds 2; Shot "34a-notification-controls" | Out-Null
    $pp = Ui-Find "Pause"; if ($pp) { Sh input tap ([int]$pp.X) ([int]$pp.Y); Start-Sleep -Seconds 1; "34 notification pause: " + (Session-State); $pl = Ui-Find "Play"; if ($pl) { Sh input tap ([int]$pl.X) ([int]$pl.Y); Start-Sleep -Seconds 1; "34 notification play: " + (Session-State) } } else { "34: no Pause button found in the shade: " + (Ui-Texts) }
    Sh cmd statusbar collapse; Start-Sleep -Seconds 1
    Sh locksettings set-pin 1234 | Out-Null
    Sh input keyevent 26; Start-Sleep -Seconds 8; "33 screen off 8 s: " + (Session-State) + ", " + ((Sh dumpsys power | Select-String 'mWakefulness=' | Select-Object -First 1).Line.Trim())
    $w = (Sh dumpsys power | Select-String 'PiePlayer:playback' | Select-Object -First 1); "33 keeps the phone awake for audio: " + [bool]$w
    Sh input keyevent 26; Start-Sleep -Seconds 2; Shot "33b-lock-screen-controls" | Out-Null
    Sh input tap 935 790; Start-Sleep -Seconds 2; "33 lock-screen pause: " + (Session-State)
    Sh input tap 935 790; Start-Sleep -Seconds 2; "33 lock-screen play: " + (Session-State)
    Sh input swipe 540 1800 540 600 200; Start-Sleep -Seconds 1; Sh input text 1234; Sh input keyevent 66; Start-Sleep -Seconds 2
    Sh locksettings clear --old 1234 | Out-Null; Sh locksettings set-disabled true | Out-Null
    A emu gsm call 5551234 | Out-Null; Start-Sleep -Seconds 4; "audio during a call: " + (Session-State)
    A emu gsm cancel 5551234 | Out-Null; Start-Sleep -Seconds 4; "audio after the call: " + (Session-State)
    # 32. open with for audio
    Sh am force-stop $Pkg; Start-Sleep -Seconds 1; A logcat -c
    Sh am start -a android.intent.action.VIEW -d "content://com.android.externalstorage.documents/document/primary%3AMusic%2FSongs" -t vnd.android.document/directory 2>&1 | Out-Null; Start-Sleep -Seconds 3
    Ui-Tap "Ellie Goulding" -Contains | Out-Null; Start-Sleep -Seconds 3; Shot "32a-open-with-audio" | Out-Null; "32a: " + (Ui-Texts)
    Pick-Once; Start-Sleep -Seconds 5; Shot "32b-audio-opened-from-files-app" | Out-Null; "32b: " + (Session-State) + " :: " + (Start-Times)
    Sh input keyevent 85; Start-Sleep -Seconds 1; Sh input keyevent 4; Start-Sleep -Seconds 1
    # 34. keep playing in background for video
    Sh am force-stop $Pkg; Launch-App; Start-Sleep -Seconds 3
    Open-File "/sdcard/Movies/Tests/long-2h10m-clock.mp4" "video/mp4" 2>&1 | Out-Null; Start-Sleep -Seconds 4
    Pause-Player; Ui-Tap "Keep playing in background" | Out-Null; Start-Sleep -Milliseconds 700; Shot "34b-background-play-switched-on" | Out-Null; Play-Player; Start-Sleep -Seconds 1
    Sh input keyevent 3; Start-Sleep -Seconds 5; "34 video sound after Home with background play on: " + (Session-State)
    Sh cmd statusbar expand-notifications; Start-Sleep -Seconds 2; Shot "34c-video-in-background-notification" | Out-Null; Sh cmd statusbar collapse; Start-Sleep -Seconds 1
    Launch-App; Start-Sleep -Seconds 3; Shot "34d-back-to-video" | Out-Null; "34 back in the video: " + (Session-State)
    Pause-Player; Ui-Tap "Keep playing in background" | Out-Null; Start-Sleep -Milliseconds 700; Play-Player; Start-Sleep -Seconds 1
    Sh input keyevent 3; Start-Sleep -Seconds 4; "34 after Home with background play off again: " + (Session-State)
    Launch-App; Start-Sleep -Seconds 2; Sh input keyevent 4; Start-Sleep -Seconds 1
}

function Part7 {   # item 19, last because the emulator's graphics are unreliable here
    Sh am force-stop $Pkg; Sh input keyevent 3; Launch-App; Start-Sleep -Seconds 3
    Ui-Tap "Tests" | Out-Null; Start-Sleep -Seconds 2; Sh input swipe 540 1700 540 900 300; Start-Sleep -Seconds 1; Ui-Tap "long-2h10m-clock.mp4" | Out-Null; Start-Sleep -Seconds 5
    Pause-Player; Start-Sleep -Milliseconds 500; $p = Ui-Find "Picture-in-picture"; Sh input tap ([int]$p.X) ([int]$p.Y); Start-Sleep -Seconds 3
    Shot "19a-picture-in-picture-paused" | Out-Null
    Play-Player; Start-Sleep -Seconds 2; Shot "19b-picture-in-picture-playing" | Out-Null
    "19 small window: " + [bool](Sh dumpsys activity activities | Select-String 'mWindowingMode=pinned|windowingMode=pinned' | Select-Object -First 1) + ", " + (Session-State)
    $b = (Sh dumpsys activity activities | Select-String 'mBounds=Rect\((\d+), (\d+) - (\d+), (\d+)\)' | ForEach-Object { $_.Matches[0].Value } | Where-Object { $_ -match 'Rect\((\d+), (\d+) - (\d+), (\d+)\)' -and ([int]$Matches[3] - [int]$Matches[1]) -lt 900 -and [int]$Matches[2] -lt 2400 } | Select-Object -First 1)
    $m = [regex]::Match($b, 'Rect\((\d+), (\d+) - (\d+), (\d+)\)'); $cx = [int](([int]$m.Groups[1].Value + [int]$m.Groups[3].Value) / 2); $cy = [int](([int]$m.Groups[2].Value + [int]$m.Groups[4].Value) / 2)
    Sh input tap $cx $cy; Start-Sleep -Milliseconds 900; Sh input tap $cx $cy; Start-Sleep -Seconds 5
    if (-not (Alive)) { "19: EMULATOR NOT ANSWERING after expand"; return }
    Shot "19c-back-to-full-screen" | Out-Null
    $s = Screen-Size; Sh input tap ([int]($s.W / 2)) ([int]($s.H * 0.3)); Start-Sleep -Milliseconds 300
    "19 expanded: screen $($s.W)x$($s.H), picture brightness " + (Brightness "19c-back-to-full-screen") + ", controls respond " + [bool](Ui-Find "Lock screen") + ", " + (Session-State)
}
