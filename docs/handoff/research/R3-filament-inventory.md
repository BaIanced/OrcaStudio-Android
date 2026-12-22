# R3: Filament inventory loop on the phone (research, 2026-12-15)

Legend: [V] = verified from a primary source fetched for this note. [U] = unverified, secondary or from memory.

## 1. Spoolman (self-hosted spool DB)
- [V] REST under `/api/v1/`. Spool routes (master source): `GET/POST /spool`, `GET/PATCH/DELETE /spool/{id}`, `GET /spool/group`, `PUT /spool/{id}/use`, `PUT /spool/{id}/measure`, `POST /spool/{id}/tag`, `DELETE /spool/{id}/tag/{uid}`. https://raw.githubusercontent.com/Donkie/Spoolman/master/spoolman/api/v1/spool.py
- [V] `PUT /spool/{id}/use` takes `use_weight` (g) OR `use_length` (mm); they are mutually exclusive, and sending both or neither returns 400. `PUT /spool/{id}/measure {weight}` takes the gross scale weight, and the server derives the usage. (same source)
- [U] The spool tag-link routes may exist only in the newest Spoolman (seen on master). Check against the user's Spoolman version before relying on them.
- [V] WebSockets on the same paths: `/spool` (any spool change) and `/spool/{id}` (one spool), plus a root socket for all DB changes. https://donkie.github.io/Spoolman/ (ReDoc, did not render here; the claim comes from the search snippet and the source)
- [U] Filament/vendor routes mirror spool (`/filament`, `/vendor`, `/field`, `/setting`, `/info`, `/health`). Not fetched.
- [V] Moonraker: `GET/POST /server/spoolman/spool_id` (active spool, null = off), `POST /server/spoolman/proxy` (forwards any Spoolman call, `use_v2_response`), `GET /server/spoolman/status` (`pending_reports` hold `filament_used` in mm). Moonraker reports length (mm) from Klipper's extruder position, batched on a timer. https://moonraker.readthedocs.io/en/latest/external_api/integrations/
- [U] The OctoPrint plugin (mdziekon/octoprint-spoolman) tracks extrusion per tool and posts `use_length`. https://plugins.octoprint.org/plugins/Spoolman/
- [V] OrcaSlicer has no native Spoolman sync. Community tool spoolman2slicer writes Orca filament profiles from Spoolman (one-way). https://pypi.org/project/spoolman2slicer/
- [U] Bambu printers: SpoolmanSync / Home Assistant bridges map AMS trays to spools. https://community.home-assistant.io/t/spoolmansync-automatic-filament-tracking-for-bambu-lab-printers-beginner-friendly/977383

## 2. OpenPrintTag (Prusa)
- [V] Open standard, MIT licence, Python reference impl in `utils/`, machine-readable field/enum defs in `data/`. Spec at https://specs.openprinttag.org (JS-rendered, not readable here). Repo: https://github.com/OpenPrintTag/openprinttag-specification
- [V-secondary] Tag: ISO 15693 / NFC-V, NXP ICODE SLIX2 (~316-320 B). NTAG215 does NOT work. SLIX (112 B) works only in compact mode. https://help.simplyprint.io/en/article/openprinttag-nfc-standard-in-simplyprint-1hjcz8/
- [V-secondary] Payload: an NDEF record carrying CBOR in three regions: `meta` (region offsets/sizes), `main` (static: brand, material name/type, GTIN, colour, nominal weight), and `aux` (dynamic, e.g. consumed weight, written by printers). https://github.com/Houzvicka/FlipperPrintTag
- [U] NDEF MIME type `application/vnd.openprinttag`. The aux field name is `consumed_weight`. Confirm both in `data/*.yaml`.
- [V] Shipping on new Prusament spools since Oct 2025. https://help.prusa3d.com/article/openprinttag_978161
- [U] Android: NFC-V is supported via `android.nfc.tech.NfcV` (raw READ/WRITE SINGLE BLOCK commands) and `Ndef` if the tag is NDEF-formatted. Most phones read SLIX2 fine, but the antenna range is short. Write = Ndef.writeNdefMessage, or block writes for the aux region only. No Kotlin library was found, so we would port the Python CBOR layout (any JVM CBOR library works).

## 3. Bambu RFID + community formats
- [V] Bambu: MIFARE Classic 1K (FM11RF08S), sector keys derived from the UID via a KDF (`deriveKeys.py`), and a 2048-bit RSA signature over all data. Read is possible with the keys. Writing or forging is not (only exact clones work). The group asks people not to publish keys/UIDs. https://github.com/Bambu-Research-Group/RFID-Tag-Guide
- [U] The blocks hold material ID, type, colour RGBA, spool weight, filament length/diameter, temps, production date, and tray UID. See docs/BambuLabRfid.md in that repo.
- [U] Android: `MifareClassic` works only on phones with an NXP NFC controller. Many Samsung/Pixel (non-NXP) phones cannot read Classic at all. iOS cannot. Shipping the keys/KDF in an app carries legal and takedown risk. Treat this as optional or skip it. Since the printer already reports the tray data over MQTT (`ams.tray[].tag_uid`, `tray_uuid`, `remain` %) [U], there is no need to read the tag itself.
- [V-secondary] OpenSpool: NTAG215/216, NDEF JSON `{protocol:"openspool",version:"1.0",type,color_hex,brand,min_temp,max_temp}`, no remaining-weight field. https://help.simplyprint.io/en/article/openspool-nfc-standard-in-simplyprint-14b7ljb/ , https://github.com/RobThree/OpenSpool (reports Bambu read "in progress")
- [V-secondary] TigerTag: NTAG213+, raw binary pages (not NDEF), GPL-3.0, signed "TigerTag+" variant, on some eSun/Sunlu/Rosa3D spools. https://simplyprint.io/features/filament-management/nfc/tigertag
- [U] TigerTag's GPL-3.0 licence: reimplement it from the spec, and don't copy its code into our codebase.

## 4. Deducting grams after a print
- Slicer estimate: Orca G-code header has `; filament used [g]` / `[mm]` per extruder, and the 3MF `Metadata/slice_info.config` has per-filament `used_g`/`used_m` [U on exact keys]. This is available before the print, so it can pre-reserve.
- Printer-reported: Klipper/Moonraker gives exact mm from the extruder position (best). Bambu MQTT gives `mc_percent` and the AMS `remain` %, which is coarse (only for RFID spools) [U]. Prusa Connect/OpenPrintTag printers write aux consumed weight [U].
- Cancelled or failed prints: scale the estimate by the layer/progress fraction at stop (Bambu `layer_num`/`total_layer_num`, or % done). Underestimates purge/flush. Add the Orca flush volume estimate when the AMS changes filament.
- Convert mm to g: g = mm * pi*(d/2)^2 * density / 1000. Spoolman does this server-side for `use_length` from the filament's density/diameter [U].
- Correction loop: an occasional `PUT /measure` with a kitchen-scale gross weight, or a manual edit, resets drift.

## Ranked MVP proposal
1. Local spool list on the phone (Room DB) plus post-print deduction from the slicer estimate scaled by the progress fraction at end/cancel. No hardware is needed, and it plugs into the existing 3dfilamentprofiles logging hook.
2. Optional Spoolman backend: URL in settings, `GET /spool`, `PUT /use {use_weight}` after a print, and a websocket for live refresh. This makes it a client of an existing ecosystem rather than a silo.
3. Spool picker that maps the AMS tray to a spool (remember by Bambu `tray_uuid` from MQTT, with no RFID crypto).
4. NFC read of OpenPrintTag (NfcV + CBOR) and OpenSpool (NDEF JSON) to create or select a spool by tapping. Write OpenSpool/OpenPrintTag aux consumed weight later.
5. Skip: Bambu MIFARE decryption (non-NXP phones can't read it, legal risk) and TigerTag write (GPL, signed variant).
