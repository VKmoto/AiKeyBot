#!/usr/bin/env bash
# Аудит зависимостей: известные CVE в requirements.txt.
#   pip install pip-audit
#   bash backend/scripts/audit_dependencies.sh
set -euo pipefail
cd "$(dirname "$0")/.."
python -m pip_audit -r requirements.txt --progress-spinner off
