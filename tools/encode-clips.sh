set -e
cd "$(dirname "$0")/.."
# Usage: tools/encode-clips.sh [list]   (default list: tools/animals.txt)
# List columns (TAB separated): name  input  start_s  end_s  [fadeout_s, default 0.12]
# name = path under app/src/main/assets without extension, e.g. animals/dog, drums/kick, fx/switch
LIST="${1:-tools/animals.txt}"
OUT=app/src/main/assets
TARGET=-3
TAB=$(printf '\t')
names=""
while IFS="$TAB" read -r name input start end fade; do
  case "$name" in ''|'#'*) continue ;; esac
  [ -n "$fade" ] || fade=0.12
  mkdir -p "$(dirname "$OUT/$name")"
  dur=$(awk -v s="$start" -v e="$end" 'BEGIN{printf "%.3f", e-s}')
  fo=$(awk -v d="$dur" -v f="$fade" 'BEGIN{printf "%.3f", (d>f)?d-f:0}')
  case "$name" in
    drums/*) hp="" ;;               # keep the kick's low end
    *) hp="highpass=f=80," ;;
  esac
  chain="${hp}afade=t=in:st=0:d=0.01,afade=t=out:st=$fo:d=$fade"
  common="-ss $start -to $end -i $input -ac 1 -ar 44100"
  max=$(ffmpeg -hide_banner -nostats -y $common -af "$chain,volumedetect" -f null - 2>&1 \
        | sed -n 's/.*max_volume: \(-\{0,1\}[0-9.]*\) dB.*/\1/p' | tail -1)
  [ -n "$max" ] || { echo "$name: could not measure peak" >&2; exit 1; }
  gain=$(awk -v t="$TARGET" -v m="$max" 'BEGIN{printf "%.2f", t-m}')
  ffmpeg -hide_banner -loglevel error -y $common -af "$chain,volume=${gain}dB" -c:a libvorbis -q:a 3 "$OUT/$name.ogg"
  echo "$name: peak ${max} dB, gain ${gain} dB"
  names="$names $OUT/$name.ogg"
done < "$LIST"
echo "--- sizes"
[ -z "$names" ] || ls -l $names
