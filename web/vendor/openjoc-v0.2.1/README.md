# OpenJOC-Browser v0.2.1

The upstream modules, WebAssembly binary, HRTF manifest and SADIE II D1 data in
this directory are unmodified files from the
[OpenJOC-Browser v0.2.1 Chromium release](https://github.com/chyinan/OpenJOC-Browser/releases/tag/v0.2.1).
The SHA-256 of `OpenJOC-Browser-v0.2.1-chromium-standard.zip` is
`c633126016f48bd2f44271631f568520df597cd49617263d8001a0d90d0e333c`.

CurrentMusic uses the D1 profile. The upstream manifest also lists D2, which
the CurrentMusic player never requests. See [LICENSE](LICENSE) and
[THIRD_PARTY_NOTICES.txt](THIRD_PARTY_NOTICES.txt) for terms and attribution.
CurrentMusic's integration is in `worker.js` and `worklet.js`.
