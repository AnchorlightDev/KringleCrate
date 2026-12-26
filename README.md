# 🎄📦 KringleCrate

**A Secret Santa gift exchange for your Paper Minecraft server.**

Players sign up and write a wishlist, KringleCrate pairs everyone up at random, each Santa sends a real item or some
currency, and on Christmas Day everyone opens a crate of wrapped presents, one click at a time.

Full documentation, including a player guide: [anchorlight.dev/docs/products/kringlecrate](https://anchorlight.dev/docs/products/kringlecrate)

## Features

- **Opt-in event flow** with join, reveal, submit, and redeem stages.
- **Recipient assignment** for every participant, as one loop so nobody draws themselves.
- **Wishlist management** so Santas can pick the perfect present.
- **Item + Vault currency gifts** with metadata retention.
- **Crate opening**: `/kc redeem` opens a menu of wrapped presents, unwrapped one click at a time with sound and
  particles, kept anonymous or showing who each is from.
- **Falling crates**: at a player's base, their crate of gifts drops from the sky and lands ready to click open.
- **Late gifts**: a Santa who missed the deadline can still send one gift while presents are being opened.
- **Base locations**: players can share where they live, for gifts delivered in person (a mob, for example).
- **Countdowns** next to every date, so players in any timezone know how long is left.
- **Login reminders** that tell participants their next step: fill in a wishlist, send a gift, or open their gifts.
- **Admin tools**: event status, wishlist lookup, config reload, and a full reset for next year.
- **Crash-safe storage**: a gift is only taken from the giver once it is saved, and only handed to the recipient once it
  has been removed from storage, so nothing is lost or duplicated if a save fails.

## Requirements

- Paper 26.2, which runs on Java 25.
- Optional: Vault and an economy plugin, for currency gifts. Item gifts work without them.

## Installation

1. Download `kringlecrate-<version>.jar` from the
   [releases page](https://github.com/AnchorlightDev/KringleCrate/releases), or build it yourself (below).
2. Drop `kringlecrate-<version>.jar` into your server's `plugins/` folder.
3. Start the server once to generate `config.yml`.
4. Set the event dates and timezone (see below).
5. Run `/kc reload`, then `/kc status` to check the stage.

### Building from source

You need JDK 25 and Maven 3.6 or newer.

```bash
git clone https://github.com/AnchorlightDev/KringleCrate.git
cd KringleCrate
mvn clean package
```

This runs the test suite and writes `target/kringlecrate-<version>.jar`.

## Configuration

### `config.yml`
```yaml
# All event dates are ISO-local timestamps (no zone offset); event-timezone interprets them.
reveal-date: "2027-12-10T00:00:00"
redemption-start: "2027-12-25T00:00:00"
redemption-end: "2028-01-01T23:59:59"
event-timezone: "Australia/Sydney"

# Remind participants on login of their next step.
login-reminders: true

# Show who each gift is from when it is opened. Off keeps Secret Santas secret.
reveal-senders: false

# Let a Santa who has not given yet send one late gift during redemption.
late-gifts: true

# /kc redeem opens the crate menu. Set to false to hand everything over at once (same as /kc redeem all).
crate-menu: true
crate:
  present-item: RED_SHULKER_BOX   # item shown for each wrapped present
  effects: true                   # sound and particles on unwrap and on falling crates
  drop: true                      # drop the crate from the sky at the player's base
  drop-block: BARREL              # block the falling crate looks like
```

Keep the quotes around the dates. Options added in later versions are on by default even if they are missing from an
older `config.yml`, except `reveal-senders`, which is off unless set to `true`.

Leave a couple of weeks between `reveal-date` and `redemption-start` so Santas have time to find a gift. Sign-ups close
at the reveal, so open and announce them earlier to match.

### Event stages

| Stage | When | What players can do |
| --- | --- | --- |
| Sign-ups | before `reveal-date` | `/kc join`, `/kc leave`, edit wishlists |
| Gifting | `reveal-date` to `redemption-start` | `/kc reveal`, `/kc submit`, `/kc unsubmit`, `/kc gifts` (sign-ups are closed) |
| Redemption | `redemption-start` to `redemption-end` | `/kc redeem`; Santas who have not given can still `/kc reveal` and `/kc submit` one late gift |
| Ended | after `redemption-end` | only wishlists and base locations, until `/kc reset` |

Wishlists and base locations can be edited at every stage once a player has joined.

A late gift cannot be taken back with `/kc unsubmit`. It can only be opened until `redemption-end`, so if one arrives at
the last minute, move that date back and run `/kc reload`.

If a date is missing or unreadable, or the dates are out of order (each must be later than the one before), the event
stays in sign-ups (nothing opens early) and date messages show "not scheduled yet".

### Falling crates

During redemption, a player with gifts waiting gets their crate dropped from the sky when they are online and within
32 blocks of a base set with `/kc base here`. They do not need to run a command: it falls a few seconds after they arrive or log in.
It lands at the base (or just beside them, if they are standing on the spot), and right-clicking it opens the crate menu.
Setting a base during redemption with gifts waiting drops it straight away.

It drops once per visit. If it was ignored and has left, `/kc redeem` near the base, or going away and coming back, calls it
back.

The base must be open to the sky, both when it is set and when the crate falls: glass and leaves count as a roof. Anywhere
else, `/kc redeem` opens the menu directly, as it does for a base described with `/kc base set`.

The crate is only for show and is not a real block. Gifts stay in storage until they are unwrapped, so nothing is lost if
the server restarts or the player logs out. Only its owner can open it, and it leaves after five minutes if ignored.

### Timezone behavior

All event dates are interpreted in the configured `event-timezone`. If the field is missing or invalid, the server's own
timezone is used.

Minecraft does not tell the server a player's timezone, so dates are shown in the event's timezone with a countdown, for
example "10 December 2027 00:00 AEDT (in 2 days 4 hours)".

## Commands

| Command | Description |
| --- | --- |
| `/kc join` | Opt into the event and create a wishlist profile. |
| `/kc leave` | Withdraw from the event (before pairings are generated). |
| `/kc wishlist <view\|add\|remove> [item]` | Manage your gift wishlist once joined. |
| `/kc base` | See the base location you have shared. |
| `/kc base here` | Share where you are standing as your base location, and have your crate land there. Must be open to the sky. |
| `/kc base set <location>` | Share a base location in your own words. |
| `/kc base clear` | Stop sharing your base location. |
| `/kc reveal` | Reveal your recipient, and their base location if shared, after the reveal date. |
| `/kc reveal wishlist` | See your recipient's wishlist and base location. |
| `/kc submit` | Submit the item in your main hand to your recipient. |
| `/kc submit currency <amount>` | Send Vault currency instead of an item. |
| `/kc unsubmit` | Take back your most recently submitted gift. |
| `/kc gifts` | View what you have submitted so far. |
| `/kc redeem` | Open your crate of gifts during the redemption period. |
| `/kc redeem all` | Take every gift at once, without the crate menu. |
| `/kc status` | Admin: stage, participants, who has and has not given, and gifts waiting to be redeemed. |
| `/kc wishlist view <player>` | Admin: see any participant's wishlist and base location. |
| `/kc reload` | Admin: reload `config.yml` and `messages.yml`. |
| `/kc reset confirm` | Admin: clear all event data (participants, assignments, wishlists, base locations, gifts) to start a new event. |

Admin commands except the wishlist lookup also work from the console.

## Permissions

| Permission | Description |
| --- | --- |
| `kringlecrate.override` | Admin: bypass the date gates (join, reveal, submit, unsubmit) and use the admin commands. Default: op. |
| `kringlecrate.redeem` | Use the redeem command. Default: everyone. |

## How It Works

1. During sign-ups, players run `/kc join` and add wishes with `/kc wishlist add <item>`.
2. On the reveal date sign-ups close, and the first `/kc reveal` or `/kc submit` pairs everyone up at random.
3. Players use `/kc reveal` to see their recipient and `/kc reveal wishlist` to see what they want.
4. Santas submit gifts with `/kc submit` (held item) or `/kc submit currency <amount>` until redemption starts.
   Something that cannot be held, like a mob, can be delivered to the recipient's base if they shared it with `/kc base`.
   KringleCrate cannot see those deliveries, so also submit something small to be counted as having given.
5. During the redemption period, players open their gifts with `/kc redeem`, and Santas who have not given can
   still send one late gift.
6. After the event, an admin runs `/kc reset confirm` to start fresh next year.

## Notes

- If Vault or an economy plugin is missing, currency gifts are unavailable but item gifts still work. An economy
  plugin that loads after KringleCrate is picked up automatically.
- Event data lives in `plugins/KringleCrate/gifts.yml`. If that file is damaged, KringleCrate refuses to start rather
  than overwrite it; fix or restore the file and restart.
- All player-facing text is in `messages.yml` (MiniMessage format).
