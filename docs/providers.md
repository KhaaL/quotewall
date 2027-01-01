# Image and quote sources

## Images from the phone and the web

| Topic | Single image | Folder | Web address |
| --- | --- | --- | --- |
| Formats | JPEG, PNG, WebP | JPEG, PNG, WebP | JPEG, PNG, WebP |
| Kept in the app | Full copy | Small tiles. A favorite gets a full copy | Full copy |
| Amount | One at a time | 5000, the newest first | 200 at once |
| In a backup | No | No | The address |
| License shown | "Your own image" | "Your own image" | "Not checked. You chose this address." |

Every start reads the folders again. Only new and changed files are opened, to learn their size.
Folders inside the folder are read too, at any depth. Hidden files and folders, whose names start with a dot, are skipped.
An inner folder that cannot be opened is skipped. One source holds at most 5000 images.
Pictures in other formats and damaged files are counted in the message after reading.
A folder that cannot be opened keeps its list and shows the reason. Removing it in Settings also ends the app's access.

A web address must start with `https://` and lead to the image file itself. One wrong address stops the whole entry, so nothing is added by half.
An address that leads to a page or another format appears as a failed download with the reason.

The app loads 2 pictures for the screen at a time. A composition or a download can add one more each.
Error 429 means the server limits requests. The app waits for the time in `Retry-After`, up to 30 seconds, before it asks that server again. A longer wait counts as a failure.
A picture that cannot load shows the reason on its tile, such as "error 404".

## Removed services

Versions up to 0.9.0 searched Wikimedia Commons, NASA and Openverse. Favorites from them stay, with license and credit, and load from the original servers.

## Wikiquote

| Topic | Value |
| --- | --- |
| API | `https://en.wikiquote.org/w/api.php`, anonymous, English edition |
| Flow | One request for the search, one for each opened page |
| Read as a quote | Items of outer lists, 12 to 700 bytes. The first inner item is the source |
| Author | The page name for people. On other pages, the first link of the inner item |
| Skipped | Misattributed, disputed, "Quotes about", cast, notes, references, dialogue, tables, captions |
| License | CC BY-SA 4.0. The credit file names the page. The words themselves can still be protected |

Pages are written by hand, so some quotes are missed or get an incomplete source.

## Included quotes

`data/classics.json` is copied into the APK as the source "Classics". The host hands it to the core at every start, as the field `classics` of the event `boot`.
The stored list of sources and backups hold only the switch. An app update with a changed file therefore changes the quotes.
The source cannot be removed or refreshed.

The image source "Samples" (`examples/wallpapers.json`) follows the same rules, in the field `wallpapers`.
Sample wallpapers need no network and no stored copy. Backups keep them as favorites, because every phone with the app has them.

A source that an older version brought along is removed at the first start. Random quotes that came from it then come from "Classics".

## Mastodon

A Mastodon account is a quote source.

| Topic | Value |
| --- | --- |
| Input | `@name@server`, `server/@name`, or the address of the profile page |
| API | `/api/v1/accounts/lookup`, then `/api/v1/accounts/ID/statuses`, anonymous |
| Other server name | When the lookup fails, WebFinger at the domain of the handle names the server that runs the account |
| Amount | Up to 5 requests of 40 posts. Refresh in Settings reads them again |
| Skipped | Replies, boosts, posts about another post, content warnings, sensitive media, posts under 12 bytes or over 1000 characters |
| Text | Links and rows of hashtags are removed. Hashtags become tags |
| Author | A last row such as `— Seneca` names the author. Otherwise it is the poster |
| Credit | The credit file names the account and links the post |

Each account has the switch "Use image alt text instead of the post", for accounts that post quotes as pictures.
The app then reads only posts with images, and each described image gives one quote.
When a description quotes the words in the picture, such as `Text: "Be kind."`, only those words are used.
Changing the switch removes the loaded quotes and reads the account again.

"Shorten quotes" holds phrases that end a quote, separated by semicolons. The phrase and everything after it are removed.

"Random quote" in Quotes, in Settings and in the quote picker draws one post and opens Create.
It also selects the account under "Random quotes from", so later draws in Create use the same account.
Some servers answer 401 to readers without a login. The app reports that and does not ask for one.
The reason of a failed fetch appears as a message, in Settings, and in the empty collection under Quotes.

## Your own image list

A manifest is one JSON file on an HTTPS server.

| Field | Required | Meaning |
| --- | --- | --- |
| `schemaVersion` | yes | `1` |
| `name` | no | Shown in the source list. Users can rename it |
| `wallpapers[].id` | yes | Stable and unique in the file. Favorites depend on it |
| `wallpapers[].url` | yes | JPEG, PNG or WebP. Relative addresses start at the manifest |
| `wallpapers[].width`, `height` | yes | Pixels of the file |
| `wallpapers[].thumbnail` | no | About 330 pixels wide. Without it the full image loads in the grid |
| `wallpapers[].license` | for composing | `CC0-1.0`, `CC-BY-4.0`, `CC-BY-SA-4.0` or `Public domain` |
| `title`, `author`, `authorUrl`, `licenseUrl`, `tags`, `categories` | no | Shown in the details |

Limits are 8 MB per manifest and 5000 entries. Invalid entries are skipped.
A wallpaper without an accepted license can be viewed, and composing is refused.
A failed refresh keeps the entries from the last good one.

## Your own quote collection

Settings, Add a quote source takes an `https://` address, a [Mastodon account](#mastodon) or a file from the phone.
Settings, Quote file format shows this format in the app. It can copy an example and save a JSON file, a CSV file and a JSON Schema.
The schema is also in [`examples/quotes.schema.json`](../examples/quotes.schema.json).

| Field | Required | Meaning |
| --- | --- | --- |
| `schemaVersion` | on a server | `1` |
| `name` | no | Name of the collection |
| `quotes[].text` | yes | At most 20,000 bytes |
| `quotes[].author`, `source`, `language`, `tags` | no | Shown with the quote |
| `quotes[].url` | no | An `https://` page about the quote |
| `quotes[].id` | no | Unique in the file |

A file on the phone can also be CSV with the header `quote,author,source,url,language,tags`, or text with one quote per line.
The app reads a file once. Pick it again after a change. A file with the same name replaces the older version.

```json
{
  "schemaVersion": 1,
  "name": "Personal philosophy",
  "quotes": [{ "id": "q001", "text": "My own words.", "author": "", "tags": ["reflection"] }]
}
```

Quotes from sources are read-only. "Copy to my quotes" creates independent copies.

## Adding a provider in code

1. Write a file in `core/providers` with a URL builder and a parser that returns `Wallpaper` values.
2. Set a stable `id` with a provider prefix, and fill the license and credit fields.
3. Send its request in `core/app/sources.blood`, take the answer in `App.on_host`, and add it to `App.list_images` and to the lists in `native/ui`.
4. Test the parser with recorded and damaged answers.
