# Huginn Update 7: Insights

## Intent

The owner picked three insights:
- **Personal patterns in Trends:** what their own history says about shifts, sleep, rides and recovery.
- **A possible-illness warning:** resting heart rate up, HRV down, and breathing rate up, against their own normal.
- **Heat acclimation:** the watch gives no heat data, so this is a heat-exposure score built from their rides, shown
  before rides.

They said "go with your picks", so every how-choice below is mine.

## Goals

- **An illness warning that is early, specific and calm.** It names the signs and their size against the owner's own
  normal. It arrives once per day, by Telegram and as an app notification, and as a card on Today.
- **A heat acclimation level** (0–100 %) with a one-line status, on the Ride card.
- **Up to four personal patterns on Trends,** in plain sentences, each shown only when the data supports it.

## Non-goals

- Medical advice or diagnosis. The warning says "possible illness" and what to do (rest, fluids, easy training), and
  nothing more.
- New charts. Patterns are sentences.
- Tuning thresholds per person beyond the personal baselines described here.

## Anti-goals

- A warning that fires on noise. It needs at least two signs together and an established baseline.
- A pattern drawn from too few days, or from a difference too small to matter.
- Emoji anywhere (the owner's standing rule).

## Approaches

1. **Compute on the server, inside Huginn's 30-minute replay (my pick).** The replay already loads all health,
   plans, shifts and rides. It writes one `huginn_insights` row, and the illness warning becomes a Huginn event, so it
   reaches Telegram and the app's notifications through the existing path.
2. **Compute in the app from the snapshot.** The snapshot holds only 30–90 days of metrics and no rides or shift
   history, and Telegram would not get the warning.
3. **A separate cron function.** This would duplicate the loading that Huginn already does.

## Design

### New data from Garmin (the sync routine)

- `life_health.data.respiration`: the average breaths per minute during last night's sleep.
- Ride docs gain `tempC` and `feelsC`: the temperature and the feels-like at the ride's time, from Garmin's activity
  weather, converted from °F. Rides from the last 21 days that lack them are filled in on the next runs.

### Possible illness (server)

- **Baseline:** the median over local dates today−30 to today−3. A metric needs at least 14 values to count.
- **Signs**, on the latest health day (today, or yesterday if today's is not in yet):
  - resting HR at least 5 bpm above its baseline;
  - HRV at least 15 % below its baseline;
  - breathing rate at least 1.0 per minute above its baseline.
- **Status:**
  - `watch` when two or more signs are present;
  - `calibrating` when fewer than two of the three metrics have a baseline;
  - `clear` otherwise.
- **Event** `illness_watch`, once per date, sent outside the planned sleep, like the other events. Its text is plain:
  `Possible illness: resting HR +7 bpm, HRV -22%, breathing +1.4/min vs your normal. Rest, drink more, keep
  training easy today.`

### Heat acclimation (server)

- **Hot ride:** at least 20 minutes with `feelsC` of 30 or more.
- **Dose per ride:** `min(minutes, 90) / 60 × clamp((feelsC − 27) / 6, 0, 1)`.
- **Weight by age** (days before today): 1 for 0–7 days, then falling linearly to 0 at 21 days.
- **Level:** `min(100, round(10 × Σ dose × weight))`. That is about 10 hour-long rides at 33 °C or more within two
  weeks for 100 %.
- **Status:** below 35 is `low`, below 70 is `building`, otherwise `acclimated`. It is `unknown` when no ride in the
  last 21 days has a temperature but rides exist.
- **Line:** `Heat acclimation 60% (building), 4 hot rides in 2 weeks`. When the status is low, it adds
  `Keep hot rides shorter and easier, and drink more.`
- **Rides without a temperature** (rides typed in by hand never get one): rides of 20+ minutes in the last 21 days
  that lack `feelsC` add nothing, so the line adds `; 2 rides had no temperature` and leaves out the low advice.

### Personal patterns (server)

All patterns use the last 90 days. Each needs at least 5 days in each group compared, and a minimum difference.

1. **Sleep by shift:** sleep on days with a morning, mid or night shift against days off. A day off starts no shift and
   ends no night shift. Show the shift kind with the
   largest gap when it is at least 0.5 h. Example: `You sleep 1.4 h less before morning shifts (6.1 h vs 7.5 h on
   days off).`
2. **HRV after a night shift:** the day a night shift ends against all other days. Minimum gap: 3 ms.
3. **HRV after a hard ride:** the day after a hard ride against the day after no ride. Minimum gap: 3 ms.
4. **Readiness by sleep:** nights of 7.5 h or more against under 7 h. Minimum gap: 5 points.

Each pattern has a detail line, for example `From 12 and 20 days in the last 90.`

### Storage

A table `huginn_insights` (`user_id` primary key, `data jsonb`, `computed_at`). The owner can select it, and
compute writes it on every run:
`{illness: {status, date, signs: [{metric, delta, text}]}, heat: {level, status, hotRides, text, advice}, patterns:
[{id, text, detail}]}`.

### App

- The snapshot gains `insights`. A failed read keeps the cached value.
- **Today:** an amber "Possible illness" card near the top when the status is `watch` and its date is today or
  yesterday. It shows the signs and the advice line.
- **Ride card:** the heat acclimation line, plus the advice when the status is low.
- **Trends:** a "Patterns" section, with the sentences and their detail lines, or `Patterns appear after a few weeks
  of data.` while there are under four weeks of days, and `No clear patterns in your data yet.` after that.
- **Notification** text for `illness_watch`: the title is "Possible illness", the body lists the signs.

## Left to the builder

The exact sentence for each pattern follows the examples; card styling follows the existing cards.
