#!/usr/bin/env bash
# Roda tarefas Gradle só nos módulos tocados pelo diff (porta da lógica do antigo gradle-check-on-stop.sh).
# Uso (no checks.yaml): bash .moonglish/scripts/gradle-changed-modules.sh testDebugUnitTest lintDebug
# Copie para .moonglish/scripts/ no app Android. Sai com o código do Gradle (0 = ok).
set -uo pipefail
TASKS_PER_MODULE="${*:-testDebugUnitTest lintDebug}"
[ -x ./gradlew ] || { echo "gradlew não encontrado na raiz do projeto"; exit 127; }

CHANGED="$( { git diff --name-only HEAD 2>/dev/null; git ls-files --others --exclude-standard 2>/dev/null; } \
  | grep -E '\.(kt|kts|java|xml)$' | sort -u )"
if [ -z "$CHANGED" ]; then echo "nenhum arquivo Kotlin/Java/XML alterado"; exit 0; fi

MODULES=""
while IFS= read -r f; do
  d="$(dirname "$f")"
  while [ "$d" != "." ] && [ "$d" != "/" ]; do
    if [ -f "$d/build.gradle.kts" ] || [ -f "$d/build.gradle" ]; then
      MODULES="$MODULES :$(echo "$d" | tr '/' ':')"
      break
    fi
    d="$(dirname "$d")"
  done
done <<< "$CHANGED"
MODULES="$(echo "$MODULES" | tr ' ' '\n' | grep -v '^$' | sort -u | tr '\n' ' ')"
[ -z "$MODULES" ] && { echo "nenhum módulo Gradle identificado"; exit 0; }

TASKS=""
for m in $MODULES; do for t in $TASKS_PER_MODULE; do TASKS="$TASKS $m:$t"; done; done
echo "./gradlew$TASKS --continue -q"
exec ./gradlew $TASKS --continue -q
