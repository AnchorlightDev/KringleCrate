# Changelog

All notable changes to KringleCrate. Versions follow [semantic versioning](https://semver.org/).

## 1.2.0 - 2026-12-27

Changes from player feedback on the 2026 event.

### Upgrade notes

- **Santas are now anonymous by default.** An existing `config.yml` that says `reveal-senders: true` keeps showing names; set it to `false` to hide them.
- The new default dates only apply to a fresh `config.yml`. Set your own dates for the next event.

### Added

- **Falling crates**: when a player with gifts waiting is online and within 32 blocks of a base set with `/kc base here`, their crate drops from the sky, to be right-clicked open. The base must see the sky. Configure with `crate.drop` and `crate.drop-block`.
- **Late gifts**: a Santa who has not given can still use `/kc reveal` and send one gift during redemption. They are reminded on login, and an online recipient is told when it arrives. Turn off with `late-gifts: false`.
- **Base locations**: `/kc base here`, `/kc base set <location>` and `/kc base clear` optionally share a base for in-person deliveries. Only the player's Santa and admins can see it.
- **Countdowns**: dates also show how long is left, such as "in 2 days 4 hours", so they make sense in every timezone.
- `/kc submit` tells the Santa whether their recipient will see their name.

### Changed

- The default reveal date is 10 December, giving Santas two weeks to send a gift instead of five days.
- `reveal-senders` is off by default.

### Fixed

- One damaged item in `gifts.yml` no longer stops a player opening their other gifts, or breaks `/kc status`. It is skipped and kept for an admin to recover.
- An unreadable date or timezone in `config.yml` is logged once per load instead of every time the schedule is checked.
- The README no longer describes the mob capture feature removed in 1.1.0.

## 1.1.0 - 2026-12-24

Three new player commands and safety fixes for currency handling.

### Added

- **Unsubmit**: `/kc unsubmit` takes back the most recently submitted gift (item returned to inventory, currency refunded). Available between reveal and redemption only.
- **Gift list**: `/kc gifts` shows the gifts you have submitted to your recipient.
- **Leave**: `/kc leave` lets a player leave the exchange before assignments are made.

### Changed

- `/kc reveal` is blocked once the redemption period starts, since assignments are no longer relevant.
- Gifts are matched to their sender by UUID, so a Minecraft name change no longer makes old gifts invisible.
- Test suite expanded from 105 to 126 tests.

### Removed

- Mob capture feature (sneak + right-click with lead). It did not work for controller players and could not be fixed reliably.

### Fixed

- `/kc unsubmit` now verifies that the economy deposit succeeded before confirming the refund. If the deposit fails, the gift is restored so no currency is lost.
- Login reminders no longer falsely tell a player who already sent a gift that they still need to.

## 1.0.0 - 2026-12-17

The biggest KringleCrate release yet: wishlists, currency gifts, a crate of wrapped presents to open on the day, admin tools, and storage that can't lose or double a gift.

### Upgrade notes

- **Requires Paper 26.2 and Java 25.** Servers on older Minecraft versions should stay on v0.0.1.
- Every player-facing message can now be edited in a new `messages.yml` (MiniMessage format), created on first start.
- New `config.yml` options (`login-reminders`, `reveal-senders`, `crate-menu`, `crate.*`) are on by default even if missing from an older file. Set the three event dates and `event-timezone` for this year.
- Gifts stored by v0.0.1 still open after upgrading.

### Added

- **Wishlists**: `/kc wishlist add|remove|view`, and `/kc reveal wishlist` to see your recipient's list.
- **Currency gifts**: `/kc submit currency <amount>`, using Vault and any economy plugin.
- **Crate opening**: `/kc redeem` opens a chest of wrapped presents, unwrapped one click at a time with a sound and particles. `/kc redeem all` hands everything over at once, and `crate-menu: false` makes that the default.
- **Gift senders**: presents show who they are from; `reveal-senders: false` keeps Santas anonymous.
- **Login reminders**: participants are told their next step when they log in (fill in a wishlist, send a gift, open their presents). Toggle with `login-reminders`.
- **Timezone-aware dates**: `reveal-date`, `redemption-start` and `redemption-end` are read in `event-timezone`.
- **Admin tools** (`kringlecrate.override`):
  - `/kc status`: the stage, who has and hasn't given, and gifts waiting to be opened.
  - `/kc wishlist view <player>`: any participant's wishlist.
  - `/kc reload`: reload `config.yml` and `messages.yml`.
  - `/kc reset confirm`: clear all event data for next year.
- A test suite of 105 tests covering every command, the crate, reminders, the schedule and storage failures.

### Changed

- Sign-ups close on the reveal date, so the pairings cover a fixed group.
- Gift submission closes when redemption starts, so no gift can be sent too late to open.
- Pairings are made by the first `/kc reveal` or `/kc submit`, and never reshuffle.
- `kringlecrate.override` now also lets admins join, reveal and submit outside the dates. It never opens redemption early.
- Currency amounts are shown in the economy plugin's own format.
- Gift items are stored in a compact encoded form that survives server updates.

### Fixed

- **A gift could be paid out twice**: redeeming now removes gifts from `gifts.yml` and saves before handing anything over, and puts them back if the save or a money deposit fails.
- **A failed save went unnoticed**: when a gift can't be saved, the item stays in the Santa's hand and currency is refunded. Joining, wishlist edits and pairing now also undo the change and say so, instead of claiming success and losing it on restart.
- **A damaged `gifts.yml` could wipe the event**: KringleCrate now refuses to start rather than load it as empty and save over everyone's data.
- Gift entries that can't be read are kept for an admin to recover, instead of being deleted.
- An economy plugin that starts after KringleCrate is now picked up.
- A broken or out-of-order schedule now pauses the event and shows "not scheduled yet", instead of opening stages early or showing the current time as the date.
- A hand-edited, invalid pairing no longer causes errors in `/kc reveal` and `/kc submit`.
- `/kc reset` reports when its save fails.
- Reveal no longer runs off the main thread, which could generate pairings twice.
- Free inventory space counts empty slots correctly, and redeem drops any overflow at the player's feet rather than losing it.
