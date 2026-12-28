# Debian package (Windows Maven build)

From the repository root in Windows Command Prompt:

```cmd
mvn -Pdeb clean verify
```

Requires JDK 21+, Maven, and Maven repository access on the first build. There is no PowerShell, Docker, WSL, Python, dpkg, or native compiler build requirement. Maven uses jdeb 1.14 to build the package; Ant stages LF-terminated text and Java verifies the resulting archive. Normal Maven builds do not create a Debian package.

The output is `target/netcentral-<Maven version>.deb`, for example `netcentral-2.4.1.deb`. No Debian revision or architecture suffix is added. The internal version comes from Maven, and the internal architecture is `all`. The package contains the executable Spring Boot JAR, including all bundled jSerialComm native libraries, not the thin `.jar.original`.

## Target requirements

A Debian-family Linux system using systemd with a packaged Java 21 runtime available from its configured repositories. `openjdk-21-jre-headless` is preferred, with `java21-runtime-headless` providers allowed. Debian 13 is a suitable initial validation target. A manually installed JRE alone does not satisfy APT dependencies. If `/usr/bin/java` selects an older JRE, set `JAVA_BIN` in the configuration file to the Java 21+ executable.

The same payload contains native serial libraries for x86, x86-64, ARM variants, ARM64, and ppc64le. Java availability alone does not establish serial support on other architectures. amd64 and arm64 are the initial intended validation targets; neither is claimed hardware-tested by the Windows build. No native compilation occurs during packaging or installation.

## Install and configure

```sh
sudo apt install ./netcentral-2.4.1.deb
```

**Restrict access until the first administrator registers.** Net Central listens on all interfaces by default. The first registered user becomes system administrator. For local setup, decline automatic startup and set NC_BIND_ADDRESS to 127.0.0.1 in /etc/default/netcentral before starting the service. Open the web UI on the selected port and choose Register. Adjust the listener and firewall after registration if remote access is needed.

APRS Welcome Center also defaults to 8080. Choose a free port such as 8081 when running both. If a fresh install detects a TCP listener on the chosen port, it warns and skips automatic startup. Change NC_HTTP_PORT and enable the service manually.

Fresh installations use debconf to request the HTTP port (default 8080), database directory (`/var/lib/netcentral/db`), temporary directory (`/var/cache/netcentral`), and whether to enable/start the service (default yes). Noninteractive installs use these defaults or preseeded answers:

```sh
printf '%s\n' \
  'netcentral netcentral/port string 8081' \
  'netcentral netcentral/enable boolean false' \
  | sudo debconf-set-selections
sudo env DEBIAN_FRONTEND=noninteractive apt install ./netcentral-2.4.1.deb
```

Configuration is generated once at `/etc/default/netcentral`, owned by root. It is **not a dpkg conffile**: maintainer scripts create it if missing, preserve existing edits during upgrades, and remove it only on purge. Edit it directly after installation; `dpkg-reconfigure` does not overwrite an existing file. Stop the service before changing directories, move the database yourself, arrange ownership, and restart. The package never migrates databases or recursively changes ownership.

The configuration file uses shell assignments and is readable by the netcentral group. Keep it owned by root with mode 0640. NC_HTTP_PORT, NC_DB_DIR and NC_TEMP_DIR come from the prompts. NC_BIND_ADDRESS defaults to 0.0.0.0, NC_SESSION_TIMEOUT to 30m, NC_SCHEDULE_TIMEZONE to UTC and JAVA_BIN to /usr/bin/java. Set NC_COOKIE_SECURE to true for HTTPS. NC_DB_PASSWORD defaults to empty and must match the H2 password. Editing it does not rotate an existing database password.

Choose dedicated absolute data/temp directories below `/var/lib`, `/var/cache`, `/srv`, `/mnt`, `/media`, `/home/<user>`, or `/opt/<application>`. Paths may contain letters, digits, spaces, underscores, dots and hyphens. Symlinks, traversal, and trailing slashes are rejected. The installer sets the chosen database and temporary directories to mode 0700. Existing selected directories must belong to `netcentral`; parents must allow that account to traverse them. Database and temporary directories must be separate.

The `netcentral` system account owns the writable directories and belongs to `dialout` for typical Debian serial device permissions. Custom device rules may require local configuration. The temporary filesystem must permit native library loading (not `noexec`). The launcher sets `java.io.tmpdir` and a jSerialComm application ID, and verifies Java 21+. No library is downloaded at runtime.

Files:

- `/usr/share/netcentral/netcentral.jar`: root-owned application.
- `/usr/bin/netcentral`: launcher; run as `netcentral`, not root.
- `/usr/lib/systemd/system/netcentral.service`: packaged systemd unit.
- `/var/lib/netcentral`: working directory; see the journal for service logs.
- `/usr/share/doc/netcentral`: license and these instructions.

The unit is always installed. Declining automatic startup leaves it disabled. Start it later with:

```sh
sudo systemctl enable --now netcentral
sudo systemctl status netcentral
sudo journalctl -u netcentral
```

For foreground use with the service stopped: `sudo -u netcentral /usr/bin/netcentral`.

## Upgrade, remove, purge

Install a newer `.deb` with the same `apt install ./...` command. Configuration and data are preserved. An active service is stopped before replacing the JAR and started afterward; stopped/disabled services are not automatically enabled. Debian service-start policy is respected. Liquibase applies application schema migrations at startup. Back up the database while stopped before upgrading; automatic database rollback is not provided.

The old script installer and this package are alternatives. Fresh installation refuses an `NC_INSTALLATION_DIR` entry in `/etc/environment` or a service at `/etc/systemd/system/netcentral.service`. Remove the old installation separately first. Do not run the old install/uninstall scripts against a package-managed installation. No automatic import or migration is performed.

To reuse a Net Central v2 database from the script installer, follow these steps.

1. Record the current NC_DB_DIR, port and database credentials. Stop Net Central and back up the entire database directory while closed. Disable and remove the old service and script installation separately.
2. Install the package with automatic startup disabled. Copy the backed-up database files, including netcentral.mv.db, into the new empty NC_DB_DIR. Give the copied files to netcentral:netcentral and restrict access to that account. Restore the database password and other settings in /etc/default/netcentral.
3. Enable and start the service. Check the journal, sign in with the existing account and verify your archives. If first-time registration appears unexpectedly, stop the service and check the database path. Never run two instances against one database.

```sh
sudo apt remove netcentral
sudo apt purge netcentral
```

Remove stops the service and removes packaged files but preserves configuration and all data. Purge additionally removes the generated configuration and debconf/systemd-helper state. **Both preserve database, logs, temp directories and the netcentral account**, so retained files keep their ownership. Delete retained data separately only when no longer needed. On reinstall after removal, preserved service configuration is not automatically enabled/started; use systemctl explicitly.

This is a downloadable package, not an APT repository. Installing it does not enable discovery of future releases. The same `.deb` can later be indexed and distributed by a signed APT repository.

## Validation

Every `-Pdeb ... verify` checks archive layout, package metadata/version, root ownership, executable/file modes, LF script contents, exact JAR checksum, and inclusion of Boot classes and jSerialComm. This is structural validation, not a substitute for Linux lifecycle testing.

Before publishing, test in disposable Debian 13 amd64 and arm64 machines: `lintian <package>`, `dpkg-deb --info`, fresh interactive and noninteractive installs, custom port/directories, real serial enumeration, upgrade with a database and modified configuration, upgrade while disabled/stopped, removal/reinstall, purge with retained data, legacy-install refusal, and service-start denial via `policy-rc.d`. Verify `http://localhost:<port>/login`, absence of duplicate running instances, and no native-loader errors. Shell syntax checks: `sh -n` on each control script and launcher.
