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
  particles, each showing who it is from (or kept anonymous).
- **Login reminders** that tell participants their next step: fill in a wishlist, send a gift, or open their gifts.
- **Mob capture**: sneak + right-click a mob with a lead to turn it into a spawn egg that preserves the mob's full state
  (name, health, tame status, colour, etc.). The egg can be submitted as a gift with `/kc submit`, and the recipient
  right-clicks it to release the original mob.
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
reveal-date: "2026-12-20T00:00:00"
redemption-start: "2026-12-25T00:00:00"
redemption-end: "2027-01-01T23:59:59"
event-timezone: "Australia/Sydney"

# Remind participants on login of their next step.
login-reminders: true

# Hide the recipient's name behind a hover on /kc reveal (prevents shoulder-surfing).
hide-recipient-name: true

# Show who each gift is from when it is opened. Set to false to keep Secret Santas anonymous.
reveal-senders: true

# /kc redeem opens the crate menu. Set to false to hand everything over at once (same as /kc redeem all).
crate-menu: true
crate:
  present-item: RED_SHULKER_BOX   # item shown for each wrapped present
  effects: true                   # sound and particles on unwrap

# Mob capture: sneak + right-click a mob with the capture item to get a spawn egg.
mob-capture:
  enabled: true
  capture-item: LEAD              # item held to capture
  require-sneak: true             # must be sneaking to capture (avoids blocking vanilla interactions)
  blacklist:                      # entity types that cannot be captured
    - ENDER_DRAGON
    - WITHER
    - WARDEN
    - ELDER_GUARDIAN
```

Keep the quotes around the dates. Options added in later versions are on by default even if they are missing from an
older `config.yml`.

### Event stages

| Stage | When | What players can do |
| --- | --- | --- |
| Sign-ups | before `reveal-date` | `/kc join`, `/kc leave`, edit wishlists |
| Gifting | `reveal-date` to `redemption-start` | `/kc reveal`, `/kc submit`, `/kc unsubmit`, `/kc gifts` (sign-ups are closed) |
| Redemption | `redemption-start` to `redemption-end` | `/kc redeem` |
| Ended | after `redemption-end` | only wishlists, until `/kc reset` |

Wishlists can be edited at every stage once a player has joined.

If a date is missing or unreadable, or the dates are out of order (each must be later than the one before), the event
stays in sign-ups (nothing opens early) and date messages show "not scheduled yet".

### Timezone behavior

All event dates are interpreted in the configured `event-timezone`. If the field is missing or invalid, the server's own
timezone is used.

## Commands

| Command | Description |
| --- | --- |
| `/kc join` | Opt into the event and create a wishlist profile. |
| `/kc leave` | Withdraw from the event (before pairings are generated). |
| `/kc wishlist <view\|add\|remove> [item]` | Manage your gift wishlist once joined. |
| `/kc reveal` | Reveal your recipient after the reveal date. |
| `/kc reveal wishlist` | See your recipient's wishlist. |
| `/kc submit` | Submit the item in your main hand to your recipient. |
| `/kc submit currency <amount>` | Send Vault currency instead of an item. |
| `/kc unsubmit` | Take back your most recently submitted gift. |
| `/kc gifts` | View what you have submitted so far. |
| `/kc redeem` | Open your crate of gifts during the redemption period. |
| `/kc redeem all` | Take every gift at once, without the crate menu. |
| `/kc status` | Admin: stage, participants, who has and has not given, and gifts waiting to be redeemed. |
| `/kc wishlist view <player>` | Admin: see any participant's wishlist. |
| `/kc reload` | Admin: reload `config.yml` and `messages.yml`. |
| `/kc reset confirm` | Admin: clear all event data (participants, assignments, wishlists, gifts) to start a new event. |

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
   Mobs can be captured as spawn eggs (sneak + right-click with a lead) and submitted the same way.
5. During the redemption period, players open their gifts with `/kc redeem`.
6. After the event, an admin runs `/kc reset confirm` to start fresh next year.

## Notes

- If Vault or an economy plugin is missing, currency gifts are unavailable but item gifts still work. An economy
  plugin that loads after KringleCrate is picked up automatically.
- Event data lives in `plugins/KringleCrate/gifts.yml`. If that file is damaged, KringleCrate refuses to start rather
  than overwrite it; fix or restore the file and restart.
- All player-facing text is in `messages.yml` (MiniMessage format).
