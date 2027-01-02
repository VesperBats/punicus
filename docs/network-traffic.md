# Network traffic: the Traffic tab

How much data Punicus sends and receives, and on what (owner's request,
2026-12-02: "the current kbyte per second and the total since app start,
today, this week, this month. All on a separate debug screen that can be
enabled in settings. Ideally I would also see what is spend on each network
and within the networks what is spend on EL/CL maintenance traffic and
payload traffic"). This page records how that is done in Punicus. The split
into maintenance and payload needs the engine to attribute its bytes; that
is Myotis's work and comes in a later part.

## What the user sees

- **A switch in Settings → Advanced**, *Traffic tab*, under *Debug tab*: off
  by default, in Detailed view only (as the Debug tab), kept in a file of its
  own (`traffic-screen.json`). Simple mode hides the tab and keeps the switch.
- **The Traffic tab** (screen 28 of docs/wallet-ux.md), one table per source
  or sum, each with five rows:
  - **Now**: bytes per second over the last three seconds, in kB/s (1 kB =
    1,000 bytes), received, sent and both. "—" until two samples exist.
  - **Since start**: since this run of the app started.
  - **Today**, **This week** (from Monday) and **This month** (from the 1st),
    local time, the current day included.
- **Sections**: *All*; then each network (Ethereum, Gnosis Chain, Sepolia)
  with its whole and its **execution layer (EL)** and **consensus layer
  (CL)**; then *The app's own connections*: the WalletConnect relay and CoW's
  order API. A network whose light client is not counting is dimmed, saying
  why: off in Settings → Networks, or not running now (it runs while an
  account or a screen needs it). Its earlier days still show.
- **Today's metered share**: "Today on a metered connection: 2.7 MB of
  41.9 MB", or, on a device that does not report metering (the desktop), that
  it does not.
- **What is not counted**, said under the figures (below).

Byte counts are not chain data: nothing here is verified or needs to be, no
figure reaches a signature, and nothing on the tab can be acted on.

## Where the figures come from

- **The engine's counters**, per network: `StatusSnapshot.dataUsage()`
  (`io.myotis.api.DataUsage`, Myotis's docs/how-it-works/data-usage.md), read
  through the `TrafficCounterReads` port (`MyotisHost.traffic`). Its EL and CL
  counters since the light client was started. A light client that is not
  running is not counting; one started again counts from zero, which the
  recorder takes as a counter started anew.
- **The app's own connections**, `AppTrafficCounters`: the text of the
  relay's WebSocket frames and CoW's request and response bodies, as UTF-8.
- **Not counted**: IP, TCP and UDP headers; TLS; WebSocket framing and HTTP
  headers; the engine's Swarm node (Ethereum's reads from Swarm and the
  address history), fresh checkpoints and Tor,
  which the engine does not count yet. The figures are a floor. With several
  networks running, the engine shares the consensus layer's discovery
  (discv5) out evenly among them.

## How it is recorded

- **One recorder per process**, `RecordTraffic`: each sample reads every
  counter, and adds what grew since the last sample to today's bytes in the
  `TrafficLedger`, under the connection's cost at that moment, and to this
  run's totals. The rate is worked out from this run's totals over the last
  three seconds. The app-wide `FollowTraffic` and the tab's `ObserveTraffic`
  share it, so no byte is counted twice.
- **`FollowTraffic`**, the work no screen owns, samples every 30 seconds for
  the life of the process on every host, so that the week and the month have
  no gaps while the tab is closed. It follows the connection's cost
  (`ConnectionMeter`), recording what moved before a change under the old
  cost, and tells the engine (`TrafficMetering`, Myotis's
  `setNetworkMetering`), so that the engine's own per-day figures agree.
- **The tab** samples every second while it is shown, and stops five seconds
  after it is left.
- **The ledger**, `FileTrafficLedger`: `traffic.json`, app-private, the bytes
  of each local day per source, received and sent, and of those the metered
  ones; about two months (62 days) are kept. It is written at the first
  bytes, then at most every five minutes, and when the app goes to the
  background or exits (`SaveTraffic`), what moved since the last sample
  recorded first; a crash loses at most what came since the last write.
  A file this version cannot read (a newer format) is never written over.
- **A sample is committed whole**: the ledger, this run's totals and the
  counters it compares with next move together, even when the sampler is
  cancelled meanwhile (the tab left).
- **A failed read is not a restart**: a running light client whose status
  read fails answers what it said last, so its whole counter is never taken
  for a new one's.
- **Lost bytes**: a light client stopped and started again between two
  samples loses what it moved after the first of them.

## Later: maintenance and payload

Myotis counts at the socket today: it knows the layer of a byte, not why it
moved. Splitting each layer into maintenance (discovery, sessions, gossip,
following the head) and payload (proofs, blocks, receipts, logs, sending) and
counting the Swarm reader is planned in Myotis. Once a Myotis release carries
it, the network sections get those rows under EL and CL, and the ledger's
format version goes up.
