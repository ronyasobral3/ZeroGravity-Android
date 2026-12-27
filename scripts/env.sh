export ZG="/d/GitHub/OUTROS/PORT"
export PATH="$(dirname "$(which cl)"):/c/Users/ronya/AppData/Local/Programs/Python/Python313:$(cygpath -u "$LOCALAPPDATA")/Android/Sdk/cmake/3.22.1/bin:$ZG/scripts/bin:$PATH"
export CC=cl CXX=cl
export GAME="$(cygpath -m "$LOCALAPPDATA")/sr-source/games/${GAME_ID:-GAME}"
set -o pipefail
