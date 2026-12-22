# Ночной запуск координатора Signify без окна Claude (Claude Code CLI, модель Opus).
# Берёт только задачи [ ] из docs/mvp-plan.md, то есть проверенные Ассемом.
#
# Запуск из корня репозитория:  .\tools\run-plan.ps1           (все проверенные задачи)
#                               .\tools\run-plan.ps1 -Tasks 2  (только 2 задачи)
# Лог: tools\logs\run-<дата>.log. Утром: смотреть ветку ios/autopilot-<дата> и итог в логе.

param([int]$Tasks = 0)

$ErrorActionPreference = "Stop"
Set-Location (Split-Path $PSScriptRoot -Parent)

$logDir = "tools\logs"
New-Item -ItemType Directory -Force $logDir | Out-Null
$log = Join-Path $logDir ("run-" + (Get-Date -Format "yyyy-MM-dd_HH-mm") + ".log")

$arg = if ($Tasks -gt 0) { "$Tasks" } else { "" }

# Разрешено только нужное: правка файлов, агенты, сборка и тесты, git в своей ветке,
# push только в ветки ios/autopilot-*, запуск и просмотр GitHub Actions.
$allowed = @(
  "Read", "Write", "Edit", "Glob", "Grep", "Task",
  "Bash(./gradlew.bat:*)", "Bash(python .github/scripts/check_lessons.py)",
  "Bash(git status:*)", "Bash(git diff:*)", "Bash(git log:*)", "Bash(git show:*)",
  "Bash(git add:*)", "Bash(git commit:*)", "Bash(git restore:*)", "Bash(git reset:*)",
  "Bash(git fetch:*)", "Bash(git switch:*)", "Bash(git branch:*)", "Bash(git rev-parse:*)",
  "Bash(git push -u origin ios/autopilot-:*)",
  "Bash(git push --force-with-lease origin ios/autopilot-:*)",
  "Bash(gh workflow run iOS:*)", "Bash(gh run list:*)", "Bash(gh run watch:*)", "Bash(gh run view:*)",
  "Bash(ls:*)", "Bash(cat:*)", "Bash(mkdir:*)", "Bash(base64:*)"
) -join ","

"Старт: $(Get-Date)" | Tee-Object -FilePath $log
claude -p "/run-plan $arg" --model opus --allowedTools $allowed 2>&1 | Tee-Object -FilePath $log -Append
"Конец: $(Get-Date)" | Tee-Object -FilePath $log -Append
