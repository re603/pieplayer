#!/bin/bash
# Generates PiePlayer test media from the files in test-videos/.
# usage: make-media.sh <ffmpeg-bin-dir> <test-videos-dir>
FF="$1/ffmpeg.exe"
SRC="$(cygpath -m "$2")"
OUT="$SRC/generated"
mkdir -p "$OUT/video" "$OUT/audio" "$OUT/subs"
ANIME="$SRC/[SubsPlease] Mushoku Tensei S3 - 13 (1080p) [EC778232].mkv"
SQUARE="$SRC/te-invito-a-mi-mundo.mp4"
MP3A="$SRC/A Beautiful Lie - Escape The Day.mp3"
MP3B="$SRC/Ellie Goulding - Love Me Like You Do.mp3"
run() { echo "== $1"; shift; local last="${@: -1}"; if [ -s "$last" ]; then echo "   (exists, skipped)"; return; fi; "$FF" -hide_banner -loglevel error -y "$@" || echo "FAILED: $*"; }

# external subtitle files
cat > "$OUT/subs/ext-subs.srt" <<'EOF'
1
00:00:01,000 --> 00:00:05,000
EXTERNAL SRT line one (auto-loaded)

2
00:00:06,000 --> 00:00:12,000
EXTERNAL SRT line two

3
00:00:13,000 --> 00:00:40,000
EXTERNAL SRT line three, long one
EOF
cat > "$OUT/subs/spanish.srt" <<'EOF'
1
00:00:01,000 --> 00:00:20,000
SUBTITULO ESPAÑOL uno

2
00:00:21,000 --> 00:01:00,000
SUBTITULO ESPAÑOL dos

3
00:01:01,000 --> 00:02:00,000
SUBTITULO ESPAÑOL tres
EOF
cat > "$OUT/subs/manual-pick.ass" <<'EOF'
[Script Info]
ScriptType: v4.00+
PlayResX: 1280
PlayResY: 720

[V4+ Styles]
Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
Style: Default,Arial,48,&H0000FFFF,&H000000FF,&H00000000,&H00000000,-1,0,0,0,100,100,0,0,1,3,0,2,10,10,40,1
Style: Top,Arial,40,&H00FF80FF,&H000000FF,&H00000000,&H00000000,0,-1,0,0,100,100,0,0,1,3,0,8,10,10,30,1

[Events]
Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
Dialogue: 0,0:00:01.00,0:00:30.00,Default,,0,0,0,,MANUAL ASS yellow bottom
Dialogue: 0,0:00:02.00,0:00:30.00,Top,,0,0,0,,MANUAL ASS pink italic top
EOF

# 1. HEVC MKV, 3 audio tracks (AAC jpn / AC3 eng / DTS spa), 2 subtitle tracks (styled ASS eng + SRT spa), fonts kept
run "hevc multi audio/subs mkv" -ss 300 -t 120 -i "$ANIME" -ss 20 -t 120 -i "$MP3A" -ss 20 -t 120 -i "$MP3B" -i "$OUT/subs/spanish.srt" \
  -map 0:v:0 -map 0:a:0 -map 1:a:0 -map 2:a:0 -map 0:s:0 -map 3:s:0 -map 0:t \
  -c:v libx265 -preset veryfast -crf 26 -vf scale=1280:720 -pix_fmt yuv420p \
  -c:a:0 aac -b:a:0 128k -c:a:1 ac3 -b:a:1 192k -c:a:2 dca -strict -2 -ac:a:2 2 -b:a:2 768k \
  -c:s:0 copy -c:s:1 srt -c:t copy \
  -metadata:s:a:0 language=jpn -metadata:s:a:0 title="Japanese" \
  -metadata:s:a:1 language=eng -metadata:s:a:1 title="English rock song" \
  -metadata:s:a:2 language=spa -metadata:s:a:2 title="Spanish pop song" \
  -metadata:s:s:0 language=eng -metadata:s:s:0 title="English styled" \
  -metadata:s:s:1 language=spa -metadata:s:s:1 title="Spanish plain" \
  "$OUT/video/hevc-3audio-2subs.mkv"

# 2. 10-bit HEVC
run "hevc 10bit" -ss 600 -t 30 -i "$ANIME" -map 0:v:0 -map 0:a:0 -c:v libx265 -preset veryfast -crf 24 -pix_fmt yuv420p10le -c:a copy "$OUT/video/hevc-10bit.mkv"

# 3. AVI: Xvid + MP3
run "avi xvid" -ss 700 -t 60 -i "$ANIME" -map 0:v:0 -map 0:a:0 -c:v libxvid -q:v 5 -vf scale=854:480 -c:a libmp3lame -b:a 128k "$OUT/video/xvid-mp3.avi"

# 4. MOV
run "mov" -t 40 -i "$SQUARE" -c:v copy -c:a copy -f mov "$OUT/video/h264-aac.mov"

# 5. old formats
run "wmv" -ss 760 -t 40 -i "$ANIME" -map 0:v:0 -map 0:a:0 -c:v wmv2 -b:v 1500k -vf scale=640:360 -c:a wmav2 -b:a 128k "$OUT/video/old-wmv2.wmv"
run "mpg" -ss 800 -t 40 -i "$ANIME" -map 0:v:0 -map 0:a:0 -c:v mpeg2video -b:v 2500k -vf scale=720:480 -c:a mp2 -b:a 192k "$OUT/video/old-mpeg2.mpg"
run "flv" -ss 840 -t 30 -i "$ANIME" -map 0:v:0 -map 0:a:0 -c:v libx264 -preset veryfast -vf scale=854:480 -c:a aac -ar 44100 "$OUT/video/h264-aac.flv"
run "ts"  -ss 870 -t 30 -i "$ANIME" -map 0:v:0 -map 0:a:0 -c:v libx264 -preset veryfast -vf scale=1280:720 -c:a ac3 -b:a 192k "$OUT/video/h264-ac3.ts"
run "3gp" -ss 900 -t 20 -i "$ANIME" -map 0:v:0 -map 0:a:0 -c:v libx264 -preset veryfast -profile:v baseline -vf scale=480:270 -c:a aac -ac 1 -ar 22050 "$OUT/video/small.3gp"

# 6. video with same-name external subtitle next to it
run "ext subs video" -ss 1000 -t 45 -i "$ANIME" -map 0:v:0 -map 0:a:0 -c:v libx264 -preset veryfast -crf 24 -vf scale=1280:720 -c:a aac "$OUT/video/ext-subs.mp4"
cp "$OUT/subs/ext-subs.srt" "$OUT/video/ext-subs.srt"

# 7. long video 2h10m with a burned-in clock so seeking can be checked by eye
run "long 2h10m" -f lavfi -i "testsrc2=size=640x360:rate=10" -f lavfi -i "sine=frequency=330:sample_rate=44100" -t 7800 \
  -vf "drawtext=fontfile='C\:/Windows/Fonts/arial.ttf':text='%{pts\:hms}':fontsize=64:fontcolor=white:box=1:boxcolor=black@0.7:x=(w-tw)/2:y=h-90" \
  -c:v libx264 -preset ultrafast -crf 30 -g 50 -pix_fmt yuv420p -c:a aac -b:a 48k -ac 1 "$OUT/video/long-2h10m-clock.mp4"

# 8. broken files
head -c 300000 /dev/urandom > "$OUT/video/broken-random.mp4"
head -c 200000 "$OUT/video/ext-subs.mp4" | tail -c 150000 > "$OUT/video/broken-cut.mkv"

# 9. audio files
"$FF" -hide_banner -loglevel error -y -ss 60 -i "$SQUARE" -frames:v 1 -vf scale=600:600 "$OUT/audio/cover.jpg"
run "mp3 with cover" -t 90 -i "$MP3A" -i "$OUT/audio/cover.jpg" -map 0:a -map 1:v -c:a copy -c:v mjpeg -id3v2_version 3 \
  -metadata title="Cover Art Test" -metadata artist="PiePlayer Tests" -metadata album="Test Album" -metadata:s:v title="Album cover" -metadata:s:v comment="Cover (front)" -disposition:v attached_pic "$OUT/audio/with-cover.mp3"
run "flac" -ss 30 -t 60 -i "$MP3B" -c:a flac -metadata title="Flac Test" -metadata artist="PiePlayer Tests" "$OUT/audio/sample.flac"
run "ogg"  -ss 30 -t 60 -i "$MP3A" -c:a libvorbis -q:a 5 "$OUT/audio/sample.ogg"
run "opus" -ss 30 -t 60 -i "$MP3B" -c:a libopus -b:a 96k "$OUT/audio/sample.opus"
run "m4a"  -ss 30 -t 60 -i "$MP3A" -c:a aac -b:a 160k "$OUT/audio/sample.m4a"
run "wav"  -ss 30 -t 30 -i "$MP3B" -c:a pcm_s16le "$OUT/audio/sample.wav"
run "wma"  -ss 30 -t 60 -i "$MP3A" -c:a wmav2 -b:a 128k "$OUT/audio/sample.wma"
rm -f "$OUT/audio/cover.jpg"
echo "== done"
ls -la "$OUT/video" "$OUT/audio" "$OUT/subs"
