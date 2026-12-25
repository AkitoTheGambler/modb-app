# modb-app

This version saves the relation type in `relatedAnime`, e.g. `{"uri": "...", "relation": "Sequel"}`.

## Setting up this fork

The steps below set it up on Linux. On Windows, use Ubuntu in WSL (`wsl --install -d Ubuntu`) and run
everything there.

### 1. Install the requirements

JDK 25 (Eclipse Temurin), git and make:

```bash
sudo apt update && sudo apt install -y wget gpg git make
wget -qO - https://packages.adoptium.net/artifactory/api/gpg/key/public | gpg --dearmor | sudo tee /etc/apt/trusted.gpg.d/adoptium.gpg > /dev/null
echo "deb https://packages.adoptium.net/artifactory/deb $(awk -F= '/^VERSION_CODENAME/{print$2}' /etc/os-release) main" | sudo tee /etc/apt/sources.list.d/adoptium.list
sudo apt update && sudo apt install -y temurin-25-jdk
java -version
```

Only needed to publish the dataset (step 6): `jsonschema` and the GitHub CLI `gh`:

```bash
sudo apt install -y nodejs npm
sudo npm install -g @sourcemeta/jsonschema
sudo mkdir -p -m 755 /etc/apt/keyrings
wget -qO- https://cli.github.com/packages/githubcli-archive-keyring.gpg | sudo tee /etc/apt/keyrings/githubcli-archive-keyring.gpg > /dev/null
echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/githubcli-archive-keyring.gpg] https://cli.github.com/packages stable main" | sudo tee /etc/apt/sources.list.d/github-cli.list > /dev/null
sudo apt update && sudo apt install -y gh
```

### 2. Build

```bash
git clone https://github.com/AkitoTheGambler/modb-app.git ~/modb-app
cd ~/modb-app
./gradlew clean build
```

To update later: `cd ~/modb-app && git pull && ./gradlew clean build`.

### 3. Create the config

The app reads `config.toml` from the folder you start it in. Create a work folder with one:

```bash
mkdir -p ~/modb/downloads ~/modb/dcs
cp ~/modb-app/config.example.toml ~/modb/config.toml
nano ~/modb/config.toml
```

Set the folders in `[modb.app]`. `outputDirectory` is the clone of your dataset repository (step 6):

```toml
[modb.app]
downloadsDirectory = "/home/<you>/modb/downloads"
outputDirectory = "/home/<you>/modb/anime-offline-database"
downloadControlStateDirectory = "/home/<you>/modb/dcs"
```

**Dataset repository:** every file links to the repository it's published to (schema, license,
pictures). The default is [cedya77/anime-offline-database](https://github.com/cedya77/anime-offline-database).
To publish to [AkitoTheGambler/anime-offline-database](https://github.com/AkitoTheGambler/anime-offline-database)
instead, which has the schemas for the relation types, set:

```toml
[modb.dataset]
repository = "https://github.com/AkitoTheGambler/anime-offline-database"
branch = "main"
```

**AniDB:** the AniDB crawler needs a [registered AniDB client](https://anidb.net/software/add).
Put its name and version into `client` and `clientver` under `[modb.anidb]`, and remove
`"anidb.net"` from `disabledCrawlers`.

**Start from the existing dataset (optional):** on the first run, the app doesn't know which entries
belong together yet. The published dataset can seed that (the "merge locks"):

```bash
wget -P ~/modb https://github.com/AkitoTheGambler/anime-offline-database/releases/download/latest/anime-offline-database.jsonl.zst
cd ~/modb-app
./gradlew :lib:seedMergeLocks --args="$HOME/modb/anime-offline-database.jsonl.zst $HOME/modb/dcs"
```

### 4. FlareSolverr (for anime-planet)

anime-planet answers with a browser check, which [FlareSolverr](https://github.com/FlareSolverr/FlareSolverr)
solves. It runs in Docker (on Windows: Docker Desktop with the WSL integration turned on):

```bash
docker run -d --name flaresolverr -p 8191:8191 --restart unless-stopped ghcr.io/flaresolverr/flaresolverr:latest
```

Then enable it in `config.toml`:

```toml
[modb.app.challenge]
solverUrl = "http://localhost:8191/v1"
```

### 5. Run

```bash
cd ~/modb
java -jar ~/modb-app/app/build/libs/modb-app.jar
```

A full run takes a long time. Start it in `tmux` (`sudo apt install -y tmux`, then `tmux`) so it
keeps running when you close the terminal. It may ask for your sudo password: the app uses it to
change the IP address when a site blocks it. An unfinished run continues in the week it started in
when you start it again.

### 6. Publish the dataset

Once: clone the dataset repository from step 3 as the `outputDirectory` and log in to GitHub
(for cedya77's, write `cedya77` instead of `AkitoTheGambler`):

```bash
git clone https://github.com/AkitoTheGambler/anime-offline-database.git ~/modb/anime-offline-database
cd ~/modb/anime-offline-database
gh auth login
gh repo set-default AkitoTheGambler/anime-offline-database
```

After each run:

```bash
cd ~/modb/anime-offline-database
git pull
nano release-notes.md    # what changed this week
make weekly
```

`make weekly` asks once for your GitHub username and a token. A fine-grained token with access to
only the dataset repository and "Contents: Read and write" is enough. It's stored in
`~/.github_token`.

## Blocked IP addresses

The anidb and anisearch crawlers change their IP address when a site starts refusing requests:

* By default, the app restarts the network device so an IPv6 connection with SLAAC gets a new
  address. This needs a routed IPv6 prefix, `sudo` and `ifconfig`.
* Where that returns the same address (most hosted machines), set a pool of proxies instead:

```toml
[modb.app.network]
proxies = ["socks5://host:port", "http://host:port"]
```

## Settings

All settings are in `config.toml`. These are the ones in `config.example.toml`:

**`[modb.app]`**

| Setting | What it does |
|---|---|
| `downloadsDirectory` | Where the downloaded pages are stored, one folder per week. |
| `outputDirectory` | The clone of the dataset repository; the finished dataset files are written there. |
| `downloadControlStateDirectory` | What was downloaded when, so a run knows what to download again. |
| `disabledCrawlers` | Sites that aren't crawled, e.g. `["anidb.net"]`. Sites: `anidb.net`, `anilist.co`, `anime-planet.com`, `animenewsnetwork.com`, `anisearch.com`, `kitsu.app`, `livechart.me`, `myanimelist.net`, `simkl.com`. |

**`[modb.dataset]`**

| Setting | What it does |
|---|---|
| `repository` | The dataset repository the files link to (schema, license, pictures). Default: cedya77's. |
| `branch` | Its branch. Default: `main`. |

**`[modb.app.challenge]`**

| Setting | What it does |
|---|---|
| `solverUrl` | Address of FlareSolverr, e.g. `http://localhost:8191/v1`. Needed for anime-planet, and for AniDB with `source = "website"`. |

**`[modb.app.crawler]`**

| Setting | What it does |
|---|---|
| `deadEntriesToRecheck` | How many entries are requested again per run: dead entries of AniList, Kitsu and MAL (highest IDs first) and pending entries of AniDB (longest unchecked first). `0` = none. |

**`[modb.core.httpclient]`**

| Setting | What it does |
|---|---|
| `maxRetries` | Retries after server errors and timeouts, for all sites. Default: `5`. |

**`[modb.anidb]`**

The AniDB API allows around 250 requests per IP address per day.

| Setting | What it does |
|---|---|
| `source` | `api` (the AniDB HTTP API, needs a client) or `website` (needs FlareSolverr). Default: `api`. |
| `client`, `clientver` | Name and version of your [registered AniDB client](https://anidb.net/software/add). |
| `banRetries` | How often the API is tried again while it answers "banned", before the AniDB crawler stops. Default: `5`. |
| `switchConnectionOnApiBan` | `true` switches to the next proxy of `[modb.app.network] proxies` on a ban instead of waiting. Default: `false`. |

## Licence

AGPL-3.0, the same as the original. If you run a modified version of this software as a network
service, you must offer its source to the users of that service.

The dataset this software produces is published separately under the Open Database License.
