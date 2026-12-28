# Net Central

## What is this?

Net Central allows you to maintain situational awareness using APRS in emergency and non-emergency situations.  
  
Using an APRS net, you can coordinate and track all participants. Adding objects and providing well-known reporting information, you will enrich the APRS ecosystem with important near-time information.  

## How APRS nets work
  
Start a net and let people know about it. Nets can be announced as bulletins when started.  

Operators can then participate by checking in and out of a net by sending APRS messages to the callsign of the net.  

  
List of valid commands sent as APRS messages to the net callsign:

CI - Check in to net

CO - Check out of net

I - Send net info (name, voice frequency, description)

S status - report your status so other participants know what you are doing

STG - report your status color as green.

STY - report your status color as yellow.

STR - report your status color as red.

T callsign - set tactical callsign for net

F frequency - report your voice freqency that you are monitoring

X n - report your transmit power n in watts

E (BATTERY, COMMERCIAL, GENERATOR, NONE, SOLAR) - report your electrical power type

B (BATTERY, COMMERCIAL, GENERATOR, NONE, SOLAR) - report your backup electrical power type

Y (APPLIANCE, BASE, HANDHELD, INTERNET, MOBILE, OTHER) - report your radio style

M - send message to all participants in net

MC - send message to only net control

R n - replay last n messages sent to the net (n is a number)

L - list net participants, their callsigns, status, location, and voice freqency monitored

P callsign - ping callsign to test connectivity

O callsign - get known operational status of a station by its callsign

Q - send a question to all participants in net

Q - send a Request for Information strip as a question to all participants in net

A n - answer question n sent to the net

A Sn - answer strip question Sn sent to the net

QL - send a list of unanswered questions

QR n - Report on question n and its answers

INV callsign[,callsign2,...] - invite one or more callsigns to a net  

NCI - toggle notification of all check-ins and check-outs (default OFF)

H - display help message of all commands

  
CI, CO, T, F, X, E, B, NCI and Y can all be combined in a single message (ex: CI X 50 E COMM B SO NCI)

  
You must be a registered user on Net Central to start and close nets, but any operator with APRS can participate!


## Build notes

Net Central is a Maven-based build.  

From the root directory, run "mvn clean package".  This will build all java components.

You may also use your favorite IDE that supports maven projects, such as VS Code.  


## Installation notes

### Debian and Ubuntu

Download the .deb from the release and run the following command in its directory, substituting your release version.

    sudo apt install ./netcentral-2.5.0.deb

Restrict access until you register the first administrator. The default port is 8080. Choose another if APRS Welcome Center already uses it. See the [Debian package guide](installers/apt-debian/README.md) for configuration, upgrades, backups and switching from the Linux script installer.

Build the package from the project root with Maven and JDK 21.

    mvn -Pdeb clean verify

### Script installers

Each release in Github has a netcentral_installer.sh / netcentral_installer.bat file  (also found under the installers directory).

Run the operating system specific version to download, install and configure Net Central properly.

  

### Operating System specifics

#### Linux

##### Port number usage
If you attempt to change port numbers other than the defaults, remember that Linux restricts the use of port numbers below 1024 to root without extra effort.  

##### Firewall settings

Ensure that port 8080 is open on the server's firewall. Failure to open these ports will prevent external UI and API access.  

#### Windows

##### Firewall settings

Ensure that port 8080 is open on the server's firewall. Failure to open these ports will prevent external UI and API access.  


### Java

Java 21 JDK is preferred for build, and a JRE based on Java 21 for execution.  

Obtain the Java 21 JDK for your specific platform and build using maven or your favorite IDE supporting maven projects.


## Running Net Central

Net Central is composed of a single JAR file that contains all of the required sofware.


### Running Net Central Server

To run the JAR file, specify:  
    java -jar netcentral-2.5.0.jar


## License
  
This software is licensed under GPL v3.  For more information, see LICENSE file.  

## REST API documentation

After signing in, open `/swagger-ui.html` (also linked from Help). Generated OpenAPI
is available at `/v3/api-docs` and `/v3/api-docs.yaml`. Only `/api/v1/**` REST routes
are documented; HTML page controllers are excluded. Documentation requires login.
Swagger UI uses your existing session and fetches the session CSRF token for each
mutation. Try it out performs real operations with the same role and ownership checks
as other clients. Generic JSON request bodies may need the detailed contracts in `docs/`.
No Node.js runtime or build step is required.


## NDJSON communication instances

Choose **NDJSON** in Communications, enter the APRS JSON server origin URL, and
use **Discover feeds** to select one source connection. A server-issued transmission
key is required; grant it TX permission for that source and enable TX on the server.
HTTPS is required except for loopback HTTP. Pause the instance to disconnect it.
The optional digipeater path overrides the packet path. The server controls transmit
spacing, so client RF spacing does not apply to this type.

Keys use the existing database credential-storage approach and are never returned
by configuration APIs. Leave the key blank when editing to preserve it. Protect
and back up the database as credential-bearing data.

Only live receptions enter normal processing. Recovered stream packets appear as
**Recovered (log only)** in Communications' recent packet observations (the latest
200 entries, in memory). They do not execute commands, acknowledge messages, update
positions or last-heard routes, affect traffic counters, or suppress live duplicates.
A stream history gap is reported; unavailable history is not reconstructed.

A server queue acceptance is not a successful send. Net Central persists the request
ID before submission, waits for the server's terminal result, and counts a packet as
sent only after `sent`. Ordered groups stop at a failure or uncertain result and retain
the confirmed packet count. Individual HTTP requests have 10-second connect/read
limits; remote queued work has a 10-minute reconciliation window. There is no new
automatic APRS acknowledgment retry behavior.

After a process interruption, pending NDJSON net messages are reconciled by querying
the original request ID, never by posting it again. A confirmed result becomes SENT,
FAILED, or REJECTED; unavailable/expired server evidence becomes UNKNOWN. Messages
never submitted become DISCARDED. Existing non-NDJSON restart handling remains
unchanged. Server `sent` confirms its transport write, not reception or an APRS ACK.
Disconnecting cannot cancel work already accepted by the server.
