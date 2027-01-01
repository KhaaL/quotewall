# Privacy

QuoteWall has no server, account, analytics or cookies. Quotes and exported images stay on the device.

| Request | When | What the receiver sees |
| --- | --- | --- |
| The server of a web address added by the user | Once on adding, and again after a failure or a removed copy | IP address, image |
| `en.wikiquote.org` | A Wikiquote search, or opening a page | IP address, search words, page name |
| The server of a Mastodon account added by the user | On adding and refreshing | IP address, account name. The domain in the handle can get one request too |
| Image and quote lists added by the user | On adding, refreshing, viewing | IP address, file |
| Servers of favorites from Wikimedia Commons, NASA and Openverse, saved before 0.10.0 | Viewing, composing, downloading | IP address, image |

- A new installation contacts no server until a source, an address or a Wikiquote search asks for one.
- The app sees only the images and folders the user picks. Removing a folder in Settings ends the access.
- Images from the phone are never uploaded.
- The included quotes and wallpapers need no network. "Open the post" opens `mas.to` in the browser.
- The app sends its version and the address of its repository, `https://github.com/KhaaL/quotewall`, with every request. The address contains the name of the GitHub account.
- Version 0.10.0 erases the Openverse key that earlier versions stored.
- Requests carry no cookies and no referrer.
- Sharing hands the image to the app the user picks.
- System backup is off.
- A backup contains quotes, favorites, saved wallpapers, web addresses, sources and settings as readable text. Folders and images from the phone are left out. Store it accordingly.

A test records the requests to its own server while a quote is written and exported. It fails when the quote text appears.
