# RooTrack Storage & Backup

RooTrack is local-first. There is no account, no server, and no cloud.
Your data lives in a folder **you** choose on your phone — the vault.

## First setup

On first open, RooTrack asks you to either:

- **Create new** — pick an empty folder for a new vault, or
- **Restore existing** — pick a folder that already contains RooTrack data.

Choosing a vault folder is compulsory. There is no "app storage" option
and no skip, because data inside app storage would be deleted on
uninstall. A folder you own survives update, reinstall, and a new phone.

## Vault files

The vault folder contains plain files:

| File | Purpose |
| --- | --- |
| `expense_tracker_data.json` | Complete latest data: expenses, categories, budgets, day notes, settings |
| `expense_tracker_data.backup.json` | Previous complete copy, saved before each rewrite |
| `expenses.csv` | Human-readable mirror of your expenses |

Every save rewrites the same complete JSON file. RooTrack does not
create a new data file per save, so restore always reads one latest
file and never gets confused by old copies.

## Backup behaviour

Before each rewrite, the current data file is copied to the backup
file. If the main file is ever corrupted, RooTrack falls back to the
backup automatically. A damaged vault never overwrites its own good
backup.

## Restore

After updating, reinstalling, or moving to a new phone:

1. Open RooTrack.
2. Choose **Restore existing**.
3. Pick the same vault folder.

All expenses, budgets, day notes, and settings return. If the chosen
folder contains no RooTrack data, the app says so and asks again —
it never silently starts empty over your history.

You can also restore later from **Settings**.

**Keep your vault folder.** Do not delete or move it while RooTrack
is using it. It is your data.

## Import rules

CSV import and vault restore follow the same money rules as manual
entry:

- Same day + same category merges into one entry.
- Future-dated and impossible rows are skipped, with a count shown.
- Exact duplicates are skipped, so re-importing never double-counts.
- Written breakdowns always add up to the displayed amount.

## Privacy

RooTrack works fully offline. Nothing leaves your phone unless you
share a file yourself. No accounts, no cloud, no ads, no tracking.

Your money. Your data. Your storage. Your control.

— Pavunraj, Creator of RooTrack
