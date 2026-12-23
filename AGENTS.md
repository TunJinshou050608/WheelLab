# WheelLab repository working rules

- **Before each iteration**, read [DESIGN.md](DESIGN.md), especially its first section, “长期桌面设计方向”. Treat it as the user's enduring design brief and the scope boundary, not a feature backlog. Wait for the user's hand-drawn composition and explicit scope expansion. Keep the current independent app focused on the wheel and search; use Dot-only resources and do not start or advance Codex/Work tasks. Do not change the current implementation solely because a long-term design direction was recorded.

- This repository is private and independent from all FindMyROM and Codex projects. Do not touch other repositories.
- Use the latest verified remote revision as the starting point for new WheelLab work. Commit coherent tested changes promptly and push to this repository before reporting completion or leaving a session. Confirm the remote branch head matches the intended commit. Preserve prior revisions; do not force-push or rewrite history.
- Keep project source, build configuration, tests, design decisions and relevant verification evidence here. Do not commit private signing keys, passwords, tokens, local.properties, SDKs, caches or generated build directories.
- The user's Mac is the durable location for signing keys and other files unsuitable for GitHub. Keep those in a dedicated access-restricted location; never make the disposable cloud computer their sole storage. Do not create or replace a signing identity without respecting the user's upgrade decision.
- The initial project backup is the exact 34-file content of WheelLab-01-source.zip (SHA-256 a39b8ce7cd9acd686c46654a18a81f3b40147b9f5180e191a5349e95ffcbd391). Its v0.1.0 APK signer is documented in QA/apk-signature.txt; the old private key is not in this repository.
