# Optional service lab

Run `docker compose -f tools/lab/compose.yaml up -d` only when you explicitly want local test servers. Ports bind to loopback. Configuration is isolated in named volumes and no production library is mounted. The image digests identify the versions used for the recorded 0.7 development contracts.

Put synthetic, freely redistributable test media in `tools/lab/media`, then configure each service through its local setup page. Use separate test accounts. Keep passwords/tokens outside the repository. Do not connect this Ombi instance to production Sonarr/Radarr or download clients. A restricted requester without automatic approval is sufficient to test film and season requests.

The committed fixtures are trimmed responses for a generated 600-second film, a local trailer and a 300-second saved position. They include no user library or authentication data. `ServiceContractTest` feeds these actual response shapes through the same metadata and preview-window parsers used by the app. A recorded response test is not a live compatibility guarantee for newer server releases.

Stop the lab with `docker compose -f tools/lab/compose.yaml stop`. It retains the test configuration. This compose file and all local test runners never invoke ADB.
