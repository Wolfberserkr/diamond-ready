# Huginn Update 6: Ride weather

## Intent

The owner rides in Aruba, where the heat, the trade wind and the midday UV decide whether a ride is pleasant or a
grind. They asked for two things: **the best time to ride today, from the heat and the wind**, and **a UV and rain
warning**. The answer must fit around their shifts and their sleep, the same plan Jarvis already makes. The owner said
"go with your picks", so every how-choice below is mine, stated as such.

## Goals

- One clear line: when to ride today (or tomorrow, once today's window has passed), and what it will feel like.
- A UV warning (when UV is 8 or higher) and a rain warning (when rain is likely), on the same card.
- Jarvis and Huginn say the same thing: the Telegram briefing and the app read one computed row.

## Non-goals

- Route planning, maps or Strava segments.
- Notifications from the app. The Telegram briefing is the push channel.
- Heat acclimation (that is Update 7, Insights).
- Weather for anything other than riding: no full forecast screen.

## Anti-goals

- A window inside a shift, a sleep, a nap, or in the dark. That would be worse than no answer.
- Emoji anywhere (the owner's standing rule for this work).
- Showing a stale forecast as if it were fresh.

## Approaches

1. **Jarvis computes it on the server; the app reads it (my pick).** The tick fetches Open-Meteo once an hour, scores
   the daylight hours outside shifts and sleep, and writes one row per day. The briefing and the app read that row.
   This is the same pattern as the sleep plan, which the owner chose so that the Telegram messages and the app agree.
2. **The app fetches Open-Meteo itself.** Less server work, but Jarvis would not know. The briefing and the app could
   disagree, and the phone would need a second network path.
3. **A weather API with a key (AccuWeather and the like).** Not needed: Open-Meteo is free, needs no key, and has
   hourly UV, wind gusts and rain probability.

## Design

### Server (SoloLeveling)

**Source.** Open-Meteo `/v1/forecast` for Aruba (12.52, -70.03), with `timeformat=unixtime` so no local-time parsing
is needed. Hourly fields: temperature, apparent temperature, wind speed, gusts and direction, UV index, precipitation
probability. Daily fields: sunrise and sunset. Three forecast days. The coordinates are a constant, because the owner
only rides on the island.

**Free time.** A ride may not overlap:
- a confirmed shift, from 60 minutes before it starts to 30 minutes after it ends;
- the sleep, from 60 minutes before wind-down to 30 minutes after wake;
- a planned nap.

It must also fit between sunrise and sunset. Starts are on the hour or the half hour, and must be in the future.

**Ride length.** When Project Viking is on and its plan has a ride that day, the ride's minutes and code. Otherwise
60 minutes.

**Scoring (my numbers, tuned for Aruba).** Each hour gets a penalty:
- heat: `2 × (feels-like − 27)`, when above 27 °C;
- wind: `1 × (wind − 20)`, when above 20 km/h;
- gusts: `0.5 × (gust − 45)`, when above 45 km/h;
- UV: `1.5 × (UV − 5)`, when above 5;
- rain: `0.2 × rain %`.

A window's score is the mean over its half-hour slots. The lowest score wins, and the earlier start wins a tie.

**Verdict.**
- **Hard:** feels-like 36 °C or more, gusts 60 km/h or more, or rain 70 % or more.
- **OK:** feels-like 33 °C or more, average wind 35 km/h or more, UV 8 or more, or rain 40 % or more.
- **Good:** anything else.

**Warnings, per local day.**
- UV: the first to last hour with UV 8 or more, with the peak value.
- Rain: the first run of hours, from now on, with rain 50 % or more, with its highest chance.

**Storage.** A new table `life_ride_weather`, one row per user and local date. It holds the window (from, to,
minutes, ride code), the verdict, peak feels-like, average wind, peak gust, wind direction (8-point compass), peak UV,
peak rain, the UV span and peak, the rain span and peak, and `fetched_at`. The owner can select (RLS); the service
role writes. The tick refreshes today and tomorrow once an hour (at minute 7), or at once when today's row is missing.
A failed fetch logs an error and keeps the old rows.

**Briefing.** The fallback briefing and the routine (`sync.md` §8, through the `dayPlans` tool) gain plain-text lines,
for example:
- `Ride 07:00-08:30: good. Feels 29°, wind 24 km/h from E, start into it.`
- `UV 8+ 10:00-15:00 (peak 11)`
- `Rain likely 15:00-17:00 (70%)`

"Start into it" is added when the average wind is 20 km/h or more, so the way home has the wind behind. When no
window fits, the line is `No daylight gap for a ride today.`

### App (Huginn)

- Snapshot gains `ride: List<RideRow>?`: today and tomorrow from `life_ride_weather`. A failed read keeps the cached
  value, like plans and shifts.
- A **Ride card** on Today, under the sleep card:
  - The heading is "Ride today 07:00-08:30" or "Ride tomorrow 07:00-08:30". It uses today's row until its window
    ends, then tomorrow's.
  - The verdict line: "Good · feels 29°, wind 24 km/h from E", then "Start into the wind" when it applies.
  - The UV and rain warning lines.
  - "Forecast 09:07". It reads "Forecast from yesterday 21:07" when the forecast is older than 6 hours.
- No card when there is no row for today or tomorrow.

## Left to the builder

Card styling follows the sleep card. Wording beyond the examples above is plain, no emoji.
