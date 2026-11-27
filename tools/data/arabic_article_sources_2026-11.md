# Arabic article sources for the suggestion-vocabulary expansion

This pass uses recent general Arabic reporting and article feeds, not pre-made wordlists. Only article-derived word forms and source counts are retained; article text, headlines, descriptions, and URLs of individual articles are not stored in the vocabulary asset.

## Feed sources selected

- Al Jazeera Arabic: [official Arabic RSS](https://www.aljazeera.net/rss). Feed availability and the direct Arabic feed URL were documented at [Feeder's Al Jazeera RSS guide](https://feeder.co/knowledge-base/rss-content/al-jazeera-rss-feeds/). The Al Jazeera Arabic homepage lists news, politics, business, sport, science, health, lifestyle, travel, culture, and other sections: [aljazeera.net](https://www.aljazeera.net/).
- Sky News Arabia: [RSS feed](https://www.skynewsarabia.com/rss.xml), listed by [Feedspot's Arabic news RSS directory](https://rss.feedspot.com/arabic_news_rss_feeds/).
- BBC News عربي: [Arabic RSS feed](https://feeds.bbci.co.uk/arabic/rss.xml). BBC's [RSS service information](https://www.bbc.com/arabic/institutional/2011/01/000000_rss) describes feeds for multiple sections. The [Arabic homepage](https://www.bbc.com/arabic) lists news, economy, health and science, culture and arts, sport, and investigations.
- Al-Masry Al-Youm: [RSS feed](https://www.almasryalyoum.com/rss/rssfeed), listed in [Feedspot's Arabic news RSS directory](https://rss.feedspot.com/arabic_news_rss_feeds/).
- Almodon (Lebanon): [RSS feed](https://www.almodon.com/rss), listed in search results for the publisher's site and feed.
- France 24 عربي: [Arabic RSS feed](https://www.france24.com/ar/rss), linked from France 24's [RSS service page](https://www.france24.com/ar/%D8%AE%D8%AF%D9%85%D8%A9-RSS).
- DW عربي: [Arabic RSS feed](https://rss.dw.com/xml/rss-ar-all).
- Aswat 24: [RSS feed](https://aswat24.com/feed/), listed in [Feedspot's Arabic news RSS directory](https://rss.feedspot.com/arabic_news_rss_feeds/).
- Anadolu Arabic: [Arabic current-affairs RSS feed](https://www.aa.com.tr/ar/rss/default?cat=guncel).

## Access and extraction notes

The feed builder checks `robots.txt` separately for each RSS host and each article-page host. It skips a feed when its robots policy is unavailable or disallows the feed, and it fetches an article page only when that page URL is permitted. A sample check confirmed article text was available on pages from Al Jazeera, BBC Arabic, Al-Masry Al-Youm, Almodon, Sky News Arabia, and France 24 Arabic. Some feeds supply usable Arabic descriptions where a page cannot be extracted; those feed descriptions are processed in memory only.

Al-Sharq's RSS path and CNN Arabic's RSS path were not used because the respective robots checks disallowed the feed paths. Sources that returned non-feed content, errors, or inaccessible articles were excluded. No article passages or article titles are part of the resulting suggestion file.


## Additional Arabic publishers verified for the expanded collection

Ten additional feeds passed a live XML/content check and a `robots.txt` check using the builder's actual user-agent; one permitted same-site article page was also checked where the workflow could test it. The selected feeds are listed below. The workflow did not retain article titles or passages, and the table contains feed/service URLs only.

| Publisher | Region | Feed | Service/reference page |
|---|---|---|---|
| Asharq Al-Awsat | Saudi Arabia / regional | [RSS](https://aawsat.com/feed) | [RSS service](https://aawsat.com/rss-feed) |
| Al Arabiya | Saudi Arabia / regional | [Arabic RSS](https://www.alarabiya.net/feed/rss2/ar.xml) | [RSS service](https://www.alarabiya.net/tools/mrss) |
| Hespress | Morocco | [RSS](https://www.hespress.com/feed) | [Hespress feed](https://www.hespress.com/feed) |
| Echorouk Online | Algeria | [RSS](https://www.echoroukonline.com/feed) | [Echorouk feed](https://www.echoroukonline.com/feed) |
| Al Yaum | Saudi Arabia | [RSS](https://www.alyaum.com/rssFeed/1005) | [Arabic news RSS directory](https://rss.feedspot.com/arabic_news_rss_feeds/) |
| 24.ae | United Arab Emirates | [RSS](https://24.ae/rss.aspx) | [24.ae RSS page](https://24.ae/rss.aspx) |
| Okaz | Saudi Arabia | [RSS](https://www.okaz.com.sa/rssFeed/0) | [Arabic news RSS directory](https://rss.feedspot.com/arabic_news_rss_feeds/) |
| Alsumaria News | Iraq | [Arabic RSS](https://www.alsumaria.tv/Rss/iraq-latest-news/ar) | [Alsumaria RSS page](https://www.alsumaria.tv/Rss) |
| Elshark Online | Lebanon | [RSS](https://www.elsharkonline.com/feed/) | [Arabic news RSS directory](https://rss.feedspot.com/arabic_news_rss_feeds/) |
| Al-Watan Bahrain | Bahrain | [RSS](https://alwatannews.net/rssFeed/0) | [Al-Watan RSS page](https://alwatannews.net/rss) |

Other candidates were not added: Al-Khaleej returned HTTP 403; Tunisia Numérique did not provide a valid Arabic RSS/Atom feed; Al-Rai's feed path was disallowed; Ammon News returned HTML instead of an RSS feed; the Bahrain feed hosted at FeedBurner could not be checked under robots policy; Albawaba's robots policy could not be fetched by the builder; and Qatar's Al-Sharq feed path is disallowed for the builder's Mozilla-compatible user-agent. The earlier CNN Arabic exclusion remains in force. No individual article URLs or titles are saved in this note.
