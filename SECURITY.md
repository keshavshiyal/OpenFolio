# Security Policy

OpenFolio is a local-first, encrypted Android wealth tracker handling sensitive financial statements, ledger databases, and user-provided API keys. We take security reports seriously.

## Supported Versions

Only the latest release on `main` receives security fixes:

| Version | Supported |
| :--- | :--- |
| `v1.0.x` | Yes |
| `< v1.0.0` | No |

## Reporting a Vulnerability

**Please do not open a public GitHub issue for security vulnerabilities.**

Instead, report vulnerabilities privately through **GitHub Security Advisories** (**Security → Advisories → Report a vulnerability** in this repository) with:
- A clear description of the issue and affected component/file
- Step-by-step reproduction instructions or proof of concept
- Potential impact (e.g., key exposure, SQLCipher bypass, lock-screen bypass, PII leakage)

We aim to acknowledge reports within 72 hours and coordinate a fix before public disclosure.

## Security Architecture Summary

- **Database at Rest:** Room + SQLCipher AES-256 protected by a 32-byte random passphrase wrapped with Android Keystore (`AES/GCM/NoPadding`).
- **Imported Documents & Extracted Text:** Chunked `AES-256-GCM` encryption via Android Keystore (`LocalFileCrypto`), with Android cloud backup and device-to-device data extraction disabled (`allowBackup="false"`).
- **Network & Transport:** Cleartext HTTP is blocked globally via `network_security_config.xml` except loopback addresses (`localhost`, `127.0.0.1`, `10.0.2.2`) for local Ollama/OpenAI-compatible deployments. Remote endpoints require `https://`, and **Local-Only Mode** suppresses outbound cloud requests.
- **App Lock:** Optional biometric/device-credential lock with salted PBKDF2-HMAC-SHA256 fallback Vault PIN and `FLAG_SECURE` window protection.
