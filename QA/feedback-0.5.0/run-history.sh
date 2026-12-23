#!/usr/bin/env bash
# Run older gesture holdouts against a specified compiled class directory.
# The old harnesses' initial fast flings now cover more slots, so normalize
# ONLY their prepositioning to slow 1:1 drags to stay away from both bounds.
# No measured gesture, target check or trajectory timing is changed.
set -euo pipefail
cd "$(dirname "$0")/../.."
classes="$(cd "$1" && pwd)"
stdlib="$2"
java_bin="${JAVA_HOME:+$JAVA_HOME/bin/}java"
javac_bin="${JAVA_HOME:+$JAVA_HOME/bin/}javac"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
cp QA/one-hand-2026-12-23/*.java QA/release-0.3.0/*.java "$tmp/"
cp QA/feedback-0.3.0/{FeedbackVideoReplay,VariableLoopHoldout,CoastMeasure}.java "$tmp/"
python3 - "$tmp" <<'PY'
from pathlib import Path
import sys,re
d=Path(sys.argv[1])
for p in d.glob("*.java"):
    s=p.read_text()
    # Prevent release momentum in the initial placement, as in the prior
    # accepted replays, even if the user's fast normal gesture now travels far.
    s=re.sub(r'(release\([^)]*\+)210\)',r'\g<1>350)',s)
    s=s.replace('release(210)','release(350)')
    if p.stem in ('EccentricDirection','QuickConfirmGrid','QuickConfirm','FeedbackVideoReplay'):
        s=s.replace('base+i*10','base+i*60').replace('base+350','base+1400')
        s=s.replace('t+i*10);e.release(t+350)','t+i*60);e.release(t+1400)')
    p.write_text(s)
PY
"$javac_bin" -cp "$classes:$stdlib" -d "$tmp" QA/gesture-2026-12-23/Holdout.java "$tmp"/*.java QA/feedback-0.4.0/UpwardReplay.java QA/feedback-0.5.0/{MotionTransferReplay,DirectIntentProbe}.java
for suite in Holdout EccentricHoldout EccentricIndependent EccentricDirection QuickConfirmGrid VariableLoopHoldout CoastMeasure DirectIntentProbe;do
    "$java_bin" -cp "$tmp:$classes:$stdlib" "$suite"
done
for start in 6600 6700 6800 6900;do
    "$java_bin" -cp "$tmp:$classes:$stdlib" FeedbackVideoReplay QA/feedback-0.3.0/contact-path.csv "$start"
done
for scale in 1.4 1.46 1.55;do
    "$java_bin" -cp "$tmp:$classes:$stdlib" UpwardReplay QA/feedback-0.4.0/upward-attempt.csv "$scale"
done
"$java_bin" -cp "$tmp:$classes:$stdlib" MotionTransferReplay QA/feedback-0.5.0/loop-fast.csv QA/feedback-0.5.0/loop-small.csv
