#!/usr/bin/env bash
# Ambiente dos fluxos Maestro que rodam contra o mock do contrato (03-primeira-abertura-ate-hoje,
# 03-consentimento-respostas, 04-hoje-etapas-deslizar, 04-circulo-seguir, 04-laco,
# 04-pedaco-escolhido, 05-licao-ate-s11; os cabeçalhos dizem contra o quê cada um roda).
#
#   .maestro/mock-env.sh up     sobe o mock e o HLS, faz o adb reverse e desliga as animações
#   .maestro/mock-env.sh down   para só o que o up subiu e devolve o aparelho para a api real
#
# up:
#   - gera um HLS de 16 s em pé (9:16, 720x1280, como os trechos do feed, da Lição e da S-03) com ffmpeg
#     (4 segmentos de 4 s) em $MOCK_ENV_DIR/hls, se ainda não existir ou se o que existe tiver outra duração
#     ou outro tamanho (o HLS antigo era 640x360, deitado), e serve a pasta em 127.0.0.1:4011
#     (python3 -m http.server).
#     16 s e não 8: com o trecho tocando, a árvore de acessibilidade nunca assenta (a barra muda a cada
#     segundo) e cada toque do Maestro leva de 4 a 6 s. Fechar o aviso da sequência e o toque duplo do
#     04-laco cabem na etapa 1 só com folga; com 12 s, o toque duplo caiu na contagem (medido no
#     Galaxy A26, 2026-12-12). Os fluxos leem a duração da barra; as esperas de 60 s cobrem 16 s;
#   - compila o cmd/mock do repositório api ($MOONGLISH_API_DIR) e sobe em 127.0.0.1:4012, com
#     -hls-url http://127.0.0.1:4011/clip.m3u8;
#   - adb reverse tcp:4010 tcp:4012 (o app debug chama 127.0.0.1:4010) e tcp:4011 tcp:4011;
#   - escalas de animação do sistema em 0 (04-circulo-seguir e 05-licao-ate-s11 pedem).
# down:
#   - para só os processos cujos PIDs o up guardou em $MOCK_ENV_DIR/pids;
#   - adb reverse tcp:4010 tcp:4010 (api real da máquina), tira o tcp:4011;
#   - escalas de animação em 1.0.
#
# O mock fica na 4012 para não disputar a 4010 da máquina, onde pode estar a api real. Este script
# não para nem muda a api real nem o banco.
#
# Aparelho: o adb usa ANDROID_SERIAL quando há mais de um conectado
# (ex.: ANDROID_SERIAL=RQCY802TAQR .maestro/mock-env.sh up).
# Variáveis: MOONGLISH_API_DIR (padrão: ../moonglish-api ao lado deste repositório),
# MOCK_ENV_DIR (padrão: ${TMPDIR:-/tmp}/moonglish-mock-env).
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
API_DIR="${MOONGLISH_API_DIR:-$SCRIPT_DIR/../../moonglish-api}"
STATE_DIR="${MOCK_ENV_DIR:-${TMPDIR:-/tmp}/moonglish-mock-env}"
HLS_DIR="$STATE_DIR/hls"
PIDS="$STATE_DIR/pids"
MOCK_PORT=4012
HLS_PORT=4011
APP_PORT=4010
HLS_URL="http://127.0.0.1:$HLS_PORT/clip.m3u8"
CLIP_SECONDS=16
CLIP_SIZE=720x1280
ANIMATIONS=(window_animation_scale transition_animation_scale animator_duration_scale)

log() { printf 'mock-env: %s\n' "$*" >&2; }
die() { log "$*"; exit 1; }

port_busy() { (exec 3<>"/dev/tcp/127.0.0.1/$1") 2>/dev/null; }

# Espera a porta responder, com teto, para o up só voltar com o ambiente de pé.
wait_port() {
  local port=$1 name=$2 pid=$3 deadline=$((SECONDS + 60))
  until port_busy "$port"; do
    kill -0 "$pid" 2>/dev/null || die "$name saiu antes de escutar na $port (log: $STATE_DIR/$name.log)"
    ((SECONDS < deadline)) || die "$name não escutou na $port em 60 s (log: $STATE_DIR/$name.log)"
    sleep 0.2
  done
}

set_animations() {
  local k
  for k in "${ANIMATIONS[@]}"; do adb shell settings put global "$k" "$1"; done
}

# Duração da playlist que já existe, em segundos inteiros (soma dos #EXTINF); vazio se não há playlist.
hls_seconds() {
  [[ -s "$HLS_DIR/clip.m3u8" ]] || return 0
  awk -F'[:,]' '/^#EXTINF:/ { s += $2 } END { printf "%d", s + 0.5 }' "$HLS_DIR/clip.m3u8"
}

# Tamanho do 1º segmento que já existe, como LARGURAxALTURA; vazio se não há segmento ou ffprobe.
hls_size() {
  [[ -s "$HLS_DIR/seg00.ts" ]] && command -v ffprobe >/dev/null || return 0
  ffprobe -v error -select_streams v:0 -show_entries stream=width,height -of csv=s=x:p=0 "$HLS_DIR/seg00.ts" 2>/dev/null | head -n 1 || true
}

make_hls() {
  local have size
  have="$(hls_seconds)"
  size="$(hls_size)"
  [[ $have == "$CLIP_SECONDS" && $size == "$CLIP_SIZE" ]] && return
  [[ -n $have ]] && log "o HLS em $HLS_DIR tem $have s e ${size:-tamanho desconhecido}; gerando de novo com $CLIP_SECONDS s e $CLIP_SIZE"
  rm -rf "$HLS_DIR"
  command -v ffmpeg >/dev/null || die "ffmpeg não encontrado"
  local enc encoders
  encoders="$(ffmpeg -hide_banner -encoders 2>/dev/null || true)"
  if [[ $encoders == *" libx264 "* ]]; then enc=libx264
  elif [[ $encoders == *" libopenh264 "* ]]; then enc=libopenh264
  else die "ffmpeg sem codificador H.264 (libx264 ou libopenh264)"; fi
  mkdir -p "$HLS_DIR"
  log "gerando HLS de $CLIP_SECONDS s em $CLIP_SIZE com $enc em $HLS_DIR"
  ffmpeg -loglevel error -y \
    -f lavfi -i testsrc=size=$CLIP_SIZE:rate=25 -f lavfi -i sine=frequency=440:sample_rate=44100 -t "$CLIP_SECONDS" \
    -c:v "$enc" -b:v 600k -g 25 -pix_fmt yuv420p -c:a aac -b:a 96k \
    -hls_time 4 -hls_playlist_type vod -hls_segment_filename "$HLS_DIR/seg%02d.ts" "$HLS_DIR/clip.m3u8"
}

up() {
  [[ -s "$PIDS" ]] && die "já há um ambiente de pé ($PIDS); rode down antes"
  [[ -d "$API_DIR/cmd/mock" ]] || die "cmd/mock não encontrado em $API_DIR (ajuste MOONGLISH_API_DIR)"
  port_busy "$MOCK_PORT" && die "a porta $MOCK_PORT já está em uso; não paro processo que não subi"
  port_busy "$HLS_PORT" && die "a porta $HLS_PORT já está em uso; não paro processo que não subi"
  adb get-state >/dev/null || die "nenhum aparelho no adb (com mais de um, use ANDROID_SERIAL)"
  mkdir -p "$STATE_DIR"

  make_hls

  log "compilando o mock de $API_DIR"
  (cd "$API_DIR" && go build -o "$STATE_DIR/moonglish-mock" ./cmd/mock)

  : >"$PIDS"
  setsid nohup python3 -m http.server "$HLS_PORT" --bind 127.0.0.1 --directory "$HLS_DIR" \
    >"$STATE_DIR/hls.log" 2>&1 </dev/null &
  echo "$! hls" >>"$PIDS"
  setsid nohup "$STATE_DIR/moonglish-mock" -addr "127.0.0.1:$MOCK_PORT" -hls-url "$HLS_URL" \
    >"$STATE_DIR/mock.log" 2>&1 </dev/null &
  echo "$! mock" >>"$PIDS"

  wait_port "$HLS_PORT" hls "$(awk '$2=="hls"{print $1}' "$PIDS")"
  wait_port "$MOCK_PORT" mock "$(awk '$2=="mock"{print $1}' "$PIDS")"

  adb reverse "tcp:$APP_PORT" "tcp:$MOCK_PORT"
  adb reverse "tcp:$HLS_PORT" "tcp:$HLS_PORT"
  set_animations 0
  log "de pé: mock em 127.0.0.1:$MOCK_PORT, HLS em $HLS_URL, aparelho 4010→$MOCK_PORT e 4011→4011, animações em 0"
}

down() {
  local pid name
  if [[ -s "$PIDS" ]]; then
    while read -r pid name; do
      # Só mata se o PID ainda é o processo que o up subiu (o PID pode ter sido reusado).
      case "$name:$(ps -o args= -p "$pid" 2>/dev/null || true)" in
        hls:*http.server*"$HLS_PORT"* | mock:*moonglish-mock*)
          kill "$pid" && log "parado: $name (pid $pid)" ;;
        *) log "$name (pid $pid) já não estava rodando" ;;
      esac
    done <"$PIDS"
    rm -f "$PIDS"
  else
    log "nenhum processo guardado em $PIDS"
  fi
  if adb get-state >/dev/null 2>&1; then
    adb reverse --remove "tcp:$HLS_PORT" 2>/dev/null || true
    adb reverse "tcp:$APP_PORT" "tcp:$APP_PORT"
    set_animations 1.0
    log "aparelho: 4010→4010 (api real), sem 4011, animações em 1.0"
  else
    log "aparelho fora do adb: refaça à mão adb reverse tcp:$APP_PORT tcp:$APP_PORT e as animações em 1.0"
  fi
}

case "${1:-}" in
  up) up ;;
  down) down ;;
  *) echo "uso: $0 up|down" >&2; exit 2 ;;
esac
