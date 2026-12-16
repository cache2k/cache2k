# Refresh ahead: trace playback findings

Findings from `RefreshAheadPlaybackIT` (module `cache2k-testsuite`, package
`org.cache2k.testsuite.expiry`), December 2026. The test replays a time stamped access trace
against models of refresh ahead and prints markdown tables. It asserts nothing.

Run it with:

```
./mvnw -pl cache2k-testsuite -am -Dfast -Dtest=None -Dsurefire.failIfNoSpecifiedTests=false \
  -Dfailsafe.failIfNoSpecifiedTests=false -Dit.test=RefreshAheadPlaybackIT verify
```

## Setup

All results come from one source: the product catalog of an eCommerce website, 24 hours,
`Trace.WEBLOG424_NOROBOTS` (66319 requests, 8810 keys, at most 86.72% hits without expiry) and
the same trace with robot traffic, `Trace.WEBLOG424_ROBOTS`. The time resolution is one second.
See [Different traces](#different-traces) for why this is the main limitation.

Models (`RefreshAheadPlaybackIT.Model`):

- **expiry only**: a value expires the TTL after its load, the next request loads it.
- **timer**, the cache2k approach: the refresh is scheduled at a percentage of the TTL after a
  load. It is done if the entry was accessed at least `minAccess` times since the load. The
  request that triggered the load does not count. The threshold may differ after a load and
  after a refresh, as with `RefreshAheadPolicy.minimumAccessCount` and
  `LoadContext.isRefreshAhead()`. While a refresh runs, the previous value is served, also
  after it expired. Labels: `timer <after load>/<after refresh> @<percent>`, so
  `0/1` = `LEGACY_DEFAULT` and `1/1` = `DEFAULT` (at 100%).
- **access**, the Caffeine approach (`refreshAfterWrite`): the first access after a percentage
  of the TTL gets the current value and starts the refresh.

A load takes a configurable time: 0, fixed or log-normal. A request without a value starts a load
and waits for it. A request that finds a load running waits for the rest of it. Expiry and
refresh times count from the end of the load. A hit and a request that gets the previous value
during a refresh have latency 0. The age of a served value is the time since the end of its load.

Columns: Δhits and Δloads are relative to the baseline of each table. "used %" is Δhits /
refreshes, the share of refreshes that turned a miss into a hit.

## Model validation

`modelVersusCache2k` runs the timer model and the real cache2k with a `SimulatedClock` and a
`RefreshAheadPolicy` with the same parameters. They agree within 0.1 percentage points of hit
rate, and within about 70 hits and 50 loads, at TTL 180s:

| config | model hits / loads | cache2k hits / loads |
|---|--:|--:|
| 0/1 (LEGACY_DEFAULT) @100% | 26858 / 87965 | 26913 / 87882 |
| 1/1 (DEFAULT) @100% | 23768 / 56425 | 23836 / 56392 |
| 1/1 @90% | 23324 / 56407 | 23357 / 56397 |
| 1/2 @99% | 22670 / 54835 | 22736 / 54787 |
| 2/3 @50% | 19625 / 48665 | 19667 / 48623 |

The remaining differences come from the timer lag of cache2k.
This means the model can be used to evaluate policies, and cache2k behaves as specified.

An earlier version of the timer model counted accesses after the refresh time toward the
refresh and then backdated the refresh. That made early refresh times look better than they are:
at 50% it overstated hits by about 1300 and loads by about 5100. It is fixed.

## Findings

Reference, TTL 180s: expiry only gets 28.86% hits with 47179 loads. Without expiry the trace
gets 86.72%. Most reuse comes after gaps much longer than the TTL. No refresh setting gets
above about 41% at TTL 180s.

### Refresh at the expiry time gives the most hits per load

For every min-access setting, every TTL and both traces, refreshing at 100% of the TTL
has more hits and about the same or fewer loads than refreshing earlier:

| TTL 180s, load time 0 | hits | loads | used % |
|---|--:|--:|--:|
| DEFAULT @50% | 21090 | 55539 | 19 |
| DEFAULT @90% | 23324 | 56407 | 31 |
| DEFAULT @100% | 23768 | 56425 | 33 |

Refreshing early cuts short the value that is still valid and leaves less time to count
accesses. This supports `DEFAULT.refreshAheadTime = expiry time`. With load times, 100% still
has the most hits (next section).

### The cost of a late refresh is the age of the data

The mean age of served values rises with the refresh percentage: at TTL 180s, 27.7s for DEFAULT
@100% against 23.1s for access @50%. At TTL 3600s it is 1239s against 782s. The access
approach serves fresher data for about the same number of loads.

With a load time, the TTL is no longer a hard bound when refreshing at the expiry time, because
the previous value is served while the refresh runs. With 20s loads, DEFAULT @100% serves values
up to 199s old at a TTL of 180s. Refreshing at least one load time before the expiry keeps the
bound, at a small cost: DEFAULT @90% has about 0.6 percentage points fewer hits than @100%. A
policy can do this by returning `expiryTime - expected load time` from `refreshAheadTime`.

### Timer and access trigger have about the same trade-off

Where they overlap, the timer and access approach have about the same hits for the same
loads: interpolated between 2/3 @100% and 1/2 @100%, the timer approach matches access @65% and
@50%. The timer approach reaches further: DEFAULT @100% has more hits and fewer loads than
access @20% (TTL 180s: 23768 / 56425 against 22298 / 57539). The same holds at TTL 600s and
3600s. The minimum access count matters more than the kind of trigger.

### LEGACY_DEFAULT wastes most of its refreshes

Refreshing every loaded entry once, regardless of access (`0/1`), uses only 7–32% of its
refreshes, depending on TTL and trace. It almost doubles the loads at short TTLs and the cache
size at long TTLs. DEFAULT (`1/1`) uses 20–50% of its refreshes. The 3.0 change of the default is
right.

The min access count sets the cost per extra hit. At TTL 180s @100%: 1/1 gives +4628 hits
for +9246 loads (33% used), 1/2 gives +3605 for +7635 (32%), 2/3 gives +1706 for +1960 (47%).
The share of used refreshes grows with the TTL: DEFAULT @100% uses 26% at 60s, 33% at 180s,
40% at 600s and 50% at 3600s.

### A longer TTL beats refresh, if the data may be older

Expiry only with TTL 360s gets 36.78% hits with 41926 loads. That is fewer loads than TTL 180s
without refresh, and more hits than any refresh setting at TTL 180s (at most 35.84% with
56425 loads). Refresh ahead pays off when the TTL is fixed by how fresh the data has to be,
not as a replacement for a longer TTL.

With TTL 360s, the access approach that refreshes after 180s has 0 extra loads compared to expiry
only at 180s. Its refresh replaces the load of the miss. Compared to expiry only at 360s, it
costs +5253 loads for +2891 hits.

### Request latency: the percentiles cannot change on this trace

On this trace 66–73% of requests wait for a load. p50, p90 and p99 all fall among those requests.
Refresh lowers the share of waiting requests only slightly, so a percentile only moves
to a slightly lower position in the same load-time distribution. With a fixed load time
every percentile equals the load time. With the log-normal load time (median 1s, sigma 1):

| | p50 | p90 | p99 | waits % | mean |
|---|--:|--:|--:|--:|--:|
| expiry only | 0.62 | 3.01 | 8.88 | 72.9 | 1.199 |
| DEFAULT @100% | 0.50 | 2.81 | 8.56 | 65.9 | 1.082 |

The decrease follows from the share of waiting requests alone. For example, p90 goes from the
86.3rd to the 84.8th percentile of the load times. The load time is drawn per load, independent
of the key, so the misses a refresh prevents are a random sample and the tail of the remaining
misses keeps its shape. A percentile only drops to 0 when the hit rate exceeds it. On this
trace, the mean latency and the share of waiting requests carry the same information.

## Issue found in cache2k core (fixed)

`HeapCache.timerEventRefresh` and `WiredCache.timerEventRefresh` submitted the refresh to the
refresh executor while holding the entry lock. An executor that runs the task in the calling
thread, such as `Runnable::run` or a pool with `CallerRunsPolicy`, ran the refresh and the
loader under that lock. With assertions on, this failed `assert !Thread.holdsLock(heapEntry)` in
`EntryAction.completeProcessCallbacks`. Without assertions, a loader that reads other cache
entries could deadlock with a refresh of those entries in another thread. The timer events now
check the entry under the lock and submit outside of it. The lazy loader and refresh executors no
longer call the executor under the cache lock either. Regression test:
`RefreshAheadTest.refreshExecutorRunsInCallingThread`, also run by `RefreshAheadWiredTest`.

## Different traces

All findings come from one website trace with a low hit rate and one-second resolution. Before
we draw conclusions for the defaults, we should test with different traces:

- **A high hit rate**, above 90% to 99%. Only then do the latency percentiles measure the
  effect of refresh. The question is whether refresh moves p90 and p99 when most requests are hits.
- **Other access patterns**: an API or service cache with a small hot key set accessed at a
  steady rate (where refresh ahead is mostly used), traffic with daily peaks, bursts after
  deployments.
- **Load times from real systems**, measured per key, or at least a load time per key in the
  model: a seeded slow factor for each key, times random noise. With a load time drawn per load,
  a refresh cannot change which keys are slow. Real slow keys are slow every time.
- **Latency over the misses a refresh could prevent**: requests for a key accessed within
  the last two TTLs. Cold misses can't be prevented by any refresh and hide the effect.
- **Sub-second resolution**, for short TTLs and load times close to the TTL.
- **Bounded capacity**, to see refreshes compete with eviction.
- **Sharp expiry with refresh ahead**: requests wait instead of getting the previous value. This
  is not modeled yet.

Candidates: the public traces used for cache eviction research (for example the ARC and
LIRS traces, Twitter cache traces, the traces collected by the Caffeine simulator) where they carry
time stamps. Synthetic traces, for example Zipf-distributed keys with Poisson arrivals, can
cover the high hit rate case. A trace needs time stamps: `Trace` reads pairs of
(time in seconds, key).
