# FAQ

Short answers to the questions we get most. For deeper diagnostics see
[`TROUBLESHOOTING.md`](TROUBLESHOOTING.md).

## How do I install the plugin?

Settings → Plugins → Marketplace → search **Claude Code Native** →
Install → restart the IDE. Or install from disk using the zip from
[GitHub Releases](https://github.com/serialexperimentslainnnn/claude-code-native/releases).

After install, a "Claude Code" tool window appears on the right.

## Which Claude account does the plugin use?

**The one you sign into from the chat's sign-in card** — and the plugin holds
that credential itself, which is the part worth knowing.

A chat tab that has no credential shows a sign-in card. It runs `claude auth
login` for you, the binary opens your browser and captures the callback, and
then the plugin **harvests the resulting credential into the IDE's PasswordSafe
and deletes `~/.claude/.credentials.json`**. From then on it is handed to the
binary in the environment for each session. An `ANTHROPIC_API_KEY` typed into
the card (or into Settings ▸ Claude Code ▸ Provider) is stored the same way.

Two consequences people notice:

- **A login you made in your own terminal is also harvested**, and that file is
  deleted. Deliberate: the credential ends up in your keychain instead of a
  plaintext file. Your terminal `claude` will ask you to log in again.
- **Signing out from the dashboard clears the plugin's safe and nothing else.**
  It does not run `claude auth logout`, because that would kill your terminal's
  login too.

**Lumo Code** as the provider (offered as a beta) works the same way with your
Proton account. The chat's Lumo sign-in screen runs `lumo login` in a private
temporary folder, opens the sign-in link in your browser, and moves the resulting
session into the PasswordSafe; the folder is deleted whether the sign-in finishes,
fails or is cancelled. The agent receives only the key Proton issued for this
machine, as `LUMO_API_KEY`. A Lumo API key you type yourself is stored the same way
and takes precedence. A prompt Lumo refuses with an expired or invalid credential
opens the sign-in screen again.

- **A Lumo login made in your own terminal is also harvested**, and
  `~/.lumo/credentials.json` is deleted: your terminal `lumo` will ask you to log in
  again. A session kept in the macOS Keychain stays there and `lumo` keeps using it.
- **Chats do not sync to your Proton account**, because the agent runs with the key
  alone and not with the whole session.
- **Signing out runs `lumo logout`**, which revokes the session and the key at Proton,
  and clears the PasswordSafe. If Proton does not confirm it, the notification says so.
- **The guard judges what Lumo asks permission for.** Lumo does not ask to read or
  search inside the project, to use an MCP tool marked read-only, or for what your own
  Lumo rules allow, so the guard does not see those.
- **When a call is refused, the chat shows you why; Lumo learns it with your next
  message.** Lumo's protocol carries no reason for a refusal, so in the same turn Lumo
  only sees that the call was denied. It is told that a denial may be the guard's and
  that it is not to retry the call in another form.

Lumo can also answer through a model backend of your own. **Settings ▸ Claude
Code ▸ Lumo Code** picks Anthropic, OpenAI, OpenRouter, Ollama or LM Studio
and takes that backend's key, which is kept in the PasswordSafe and handed to
`lumo` only as `LUMO_PROVIDER` plus the backend's own variable
(`ANTHROPIC_API_KEY`, `OPENAI_API_KEY` or `OPENROUTER_API_KEY`); the two local
backends need none. With a backend of your own no Proton sign-in is asked for.
The chat names the agent that answers: with Lumo the composer asks Lumo, the
answers are signed Lumo, and the account card shows what Lumo reported.

**Every chat tab keeps its own provider.** The provider menu of a chat changes
that chat alone, so a Claude chat and a Lumo chat can be open side by side. The
provider in Settings is the one new chats start on, and a restored tab comes back
on the one it had. With Lumo, a restored chat shows the conversation Lumo replays,
*Open Previous Session* lists Lumo's conversations beside Claude's, a fork starts
a Lumo conversation of its own that carries what was said, and a message sent
while Lumo is working waits its turn. Lumo keeps its own model, apart from Claude's.

**What Lumo does not have.** Quota bars, Remote Control and *Review This Session's
Changes*. One MCP server cannot be switched off for a single chat, because Lumo
takes its servers when the chat starts; *Reconnect* restarts the chat. Effort,
extended thinking, max turns and additional directories are options of the `claude`
CLI and do not reach `lumo`. *Restore* on an edit reverts the file from the
snapshot the plugin took before the write.

The composer's counters work with Lumo too. **Context** is the figure Lumo reports.
**Output** and **reasoning** are estimated from the length of the text and carry a `~`,
because Lumo does not report them. There are no quota bars: Proton exposes no limit,
percentage or reset time.

## How do I change the model?

Click the **model chip** at the bottom of the chat composer. Selecting a
different model restarts the current session under `--resume`, so the transcript
is preserved. The default lives in **Settings ▸ Claude Code**.

## Which models are in the list?

**Whatever your binary reports** — the list is read from the `initialize` reply,
not hardcoded, so a new model appears without a plugin update. Entries are
labelled from the binary's own `description`, because its short display name
omits the version and made two generations of Opus indistinguishable.

The floating `default` alias is filtered out on purpose: the binary lists it
*and* the concrete model it resolves to, which is the same model twice, once
without a version. The plugin pins the concrete Opus 1M-context model instead,
falling back to the binary's recommendation and then to the first model listed
if that one is not on offer.

## How do I see what a session costs, and how much of my plan is left?

Open the **session dashboard** (⚙ in the chat). It shows the context breakdown,
the session cost, and the **plan limits**: every rate-limit window with its reset
time, per-model weekly buckets where your plan reports them, and the extra-credit
balance. The composer carries the same figures as its own row of labelled bars
under the status line, colour-coded, and announces a window once per threshold
crossed.

That comes from the binary's `get_usage` control request — the same numbers the
Claude apps show, so there is no longer a reason to leave the IDE for them.

## I get "Connection refused" or "Claude binary not found"

The plugin looks for `claude` on `PATH` and then at `~/.local/bin/claude`
(Linux/macOS). If neither is found, an actionable notification appears.

Fix:

1. Verify the binary exists: `which claude` (or `where claude` on Windows).
2. If it is in a non-standard location, set it in **Settings ▸ Claude Code ▸
   claude executable path**.
3. On Windows, prefer the native `claude.exe`; the extensionless npm shim cannot
   be spawned directly.

The chat also offers to install it for you when it is missing, using the
official per-OS route. The detection is re-run every few seconds while no
session is up, so installing the binary in a terminal takes effect without
closing the tab.

See [`TROUBLESHOOTING.md`](TROUBLESHOOTING.md) for more.

## Why does the plugin need my IDE's password store?

Because that is where its settings and credentials live. Since 5.5.0 the whole
settings document is in the IDE's PasswordSafe rather than in
`.idea/claude-code.xml` — they were per-project plaintext in a file people
commit, and they include an env block, which is where an API key or a
credentialed proxy URL ends up. The scope worth knowing: **since 5.7.0 the
settings are one document per IDE installation, per project** — two IDEs on the
same machine keep separate settings, and so do two projects in the same IDE.
(Between 5.5.0 and 5.7.0 there was a single global document; it is kept as the
seed a project without settings of its own starts from.)

If the safe cannot be read (a locked KWallet, say), the plugin treats that as a
failure and refuses to save over it — a failed read is not an empty
configuration.

## I configured this project in another IDE — do I have to do it again?

No. **Settings ▸ Claude Code ▸ Transfer ▸ Migrate from another IDE…** lists the
JetBrains IDEs that have run on this machine, and for the one you pick, the
projects it actually has Claude Code settings for. Choose whether you want the
general settings, the Sensitive Guard's, or its alert history.

Every JetBrains IDE shares one keychain, so nothing leaves it: the copy is from
one encrypted entry to another. What separates them is the **scope** — an entry
is keyed by the IDE's configuration directory *and* the project — which is why
this IDE has no settings for a project until something writes them. It is also
why JetBrains' own *Import Settings* does not bring these across: that copies
configuration files, and none of this is in one.

For another machine, or a colleague, use **Export settings…** and **Import
settings…** instead. An exported file deliberately **never carries your
environment variables**: that is where an API key or a credentialed proxy URL
ends up, and a file leaves the machine. Provider keys and Git host tokens are
not in it either — they have never been part of this document. A migration
between IDEs *does* carry the environment, because it never leaves the keychain.

## How do I disable restoring open chats on startup?

**Settings ▸ Claude Code** → uncheck **Restore open chats on startup**. The
plugin will then start with a single empty tab instead of reopening your
previous sessions via `--resume`.

## How do I clean up leftover diff tabs?

Close them the way you close any editor tab — the standard close shortcut, or
right-click ▸ **Close All Tabs**. Diffs opened by the plugin are real editor
tabs, not modal windows, so they stay until you close them; the plugin closes
the ones it opened when the session that opened them goes away.

## How do I undo something Claude changed?

Three different questions, three different answers, and picking the wrong one is
why this entry exists:

- **One edit** — press **Restore** on that tool card in the transcript. It asks
  Claude Code to rewind the files of that turn, and falls back to reverting the
  file from the snapshot the plugin captured before the write.
- **Everything a long run touched** — ⚙ ▸ **Review This Session's Changes…**
  opens the whole session as one diff against the state it started from. It is a
  review, not an undo: you read it, then decide.
- **A commit** — the **Git** button in the title bar. See
  [`../README.md`](../README.md).

There is no "roll back everything" button, deliberately: between Claude's edits
are your own, and reverting the lot would take yours with it. With a repository,
the IDE's Local Changes does that job and gives you a way back.

## Which IDE versions does it run in?

**Build `262.8665.258` — 2026.2 — and newer, through the 2026.3 branch.** The
floor is a build, not a version line: the chat is split between the IDE's frontend
and its backend so that it works in Remote Development, and the platform RPC that
joins the two is internal before 2026.2. The plugin uses no internal API, so
2025.3 and 2026.1 are not supported. On 2025.3.1 or 2026.1 stay on **6.0.1**; on
2025.1, 2025.2 or the first 2025.3 (`253.28294.334`), on **5.1.1**. There is no
browser-less mode to fall back to. Help ▸ About prints the build number you have.

## Does it work in Remote Development or Code With Me?

**Remote Development: yes.** The chat is drawn in JetBrains Client and the
sessions, the IDE servers, the guard and the `claude` process run on the host,
beside the project; the two talk over the platform's RPC, with no port to
forward. The plugin is installed on the host and on the client: the client gets
its copy from the Marketplace through plugin sync.

**Code With Me: the host only.** The host's chat works as in a local IDE; guests
get no chat. JetBrains is retiring Code With Me, and 2026.1 was the last release
with official support.

## How do I keep Claude on the IDE's tools in a long session?

Install [Claude Code Native — Skills and
Settings](https://github.com/serialexperimentslainnnn/claude-code-native-skills-and-settings) into
`~/.claude`. The rules God Mode puts in the system prompt say which tool replaces which; that configuration
adds the working method on **every prompt** through a `UserPromptSubmit` hook, so it never sinks as the
conversation grows, plus a skill that maps each job to its IDE tool and a catalogue of engineering-standards
skills. Clone it and run `./install.sh` (`install.ps1` on Windows); both back up what they replace and can
uninstall.

## Why does each agent get its own tab now?

Because one transcript could not hold them. A session running agents under
agents plus background tasks filled the chat with consecutive "Thought process"
rows belonging to different agents, interleaved, with no way to follow any one of
them. Each agent now has its own tab and its own transcript, nested to match who
spawned whom, and the main transcript links to an agent instead of inlining it.

Only agents **this plugin** started are shown. A session you also resumed from a
terminal leaves its own agents in the same directory, and those never appear.

## Does the plugin send my code or prompts anywhere?

No. The plugin collects nothing about you and sends nothing to us. Your
conversations go from the `claude` binary to Anthropic over the same
channel `claude` already uses in your terminal. The one other call it
makes is optional and goes to your own forge: with a GitHub or GitLab
token it asks that server about your branch, to show you your pull
requests and CI status.

## How do I send feedback?

- Bugs and features: open an issue using the templates under
  [`.github/ISSUE_TEMPLATE/`](../.github/ISSUE_TEMPLATE).
- Security: see [`../SECURITY.md`](../SECURITY.md).
- General feedback: leave a Marketplace review.
