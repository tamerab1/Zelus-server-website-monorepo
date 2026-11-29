/**
 * voteSites.js — Static configuration for each voting topsite.
 *
 * buildUrl(username) embeds the player's in-game username into the topsite
 * URL. The username is used to match the vote callback back to the player.
 *
 * SECURITY NOTE: The username alone is not a secret — anyone who knows it can
 * open the vote URL.  The real protection is the 12-hour per-username + per-IP
 * cooldown enforced server-side in /vote/submit.
 *
 * HOW TO UPDATE URLS:
 *   After submitting Karn to each topsite, replace the listing slug/ID below
 *   with the slug/ID assigned to your server's listing.
 *   - RuneLocus: the slug in the URL of your listing page
 *   - RSPS-List: the `u=` parameter from your listing's vote link
 */

/**
 * RuneList (2026-11-29): the listing id from the RuneList dashboard (the number in
 * runelist.io/toplist/server/<id>/...), baked in at build time from VITE_RUNELIST_SERVER_ID
 * (GitHub variable VITE_RUNELIST_SERVER_ID for production). Until it is set, the RuneList card is hidden.
 * "karn" is the listing's custom vote word; RuneList's callback goes to api.karnps.com/callback/runelist.
 */
export const RUNELIST_SERVER_ID = (import.meta.env.VITE_RUNELIST_SERVER_ID ?? '').trim();
const RUNELIST_VOTE_WORD = 'karn';

const VOTE_SITES = [
  {
    id:       'RUNELOCUS',
    name:     'RuLocus',
    tagline:  'Top 100 RSPS Network',
    icon:     '👑',
    /**
     * Karn's RuLocus (ex-RuneLocus) listing, renamed zelus -> karn 2026-11-28:
     * https://www.rulocus.com/top-rsps-list/karn/vote/
     *
     * RuneLocus (now rebranded RuLocus) never once sent a postback to our
     * callback endpoint despite the URL/secret being configured correctly on
     * their dashboard -- traced to this URL passing the username under `id=`,
     * which isn't a field their callback mechanism recognizes at all. Per
     * their current documented spec (rulocus.com/tutorials/callback-documentation),
     * the vote URL must carry the identifier as `callback=`, which is the
     * exact value they echo back verbatim on the postback ping. Sending both
     * `callback=` and `username=` (their docs show both together) plus
     * keeping `id=` for compatibility, in case anything still reads it.
     */
    buildUrl: (username) =>
      `https://www.rulocus.com/top-rsps-list/karn/vote/?callback=${encodeURIComponent(username)}&username=${encodeURIComponent(username)}&id=${encodeURIComponent(username)}`,
    // Matches CommandHandlerRegular.java's ::claimvote reward logic exactly.
    votePoints: 2,
    rewards: [
      '2 Vote Points',
      'Donator rank bonus points',
    ],
  },
  {
    id:       'RSPS_LIST',
    name:     'RSPS-List',
    tagline:  'RS Private Server Rankings',
    icon:     '📜',
    /**
     * u=mrboolt is Karn's actual RSPS-List listing account username (confirmed
     * live 2026-08-11 after registering the server there).
     * The id= param passes the in-game username through as the callback identifier.
     */
    buildUrl: (username) =>
      `https://www.rsps-list.com/index.php?a=in&u=mrboolt&id=${encodeURIComponent(username)}`,
    // Matches CommandHandlerRegular.java's ::claimvote reward logic exactly.
    votePoints: 1,
    rewards: [
      '1 Vote Point',
      'Donator rank bonus points',
    ],
  },
  {
    id:       'RUNERANK',
    name:     'RuneRank',
    tagline:  'RSPS Toplist',
    icon:     '🏆',
    /**
     * Karn's RuneRank listing (2026-10-21). RuneRank confirms the vote server-to-server with a signed webhook
     * (POST /api/vote/runerank) that carries the username back, so it is passed on the vote link as `username=`.
     */
    buildUrl: (username) =>
      `https://runerank.com/vote/zelus-34az?username=${encodeURIComponent(username)}`,
    // Matches VoteHandler.grantClaimedVotes (RUNERANK = +1).
    votePoints: 1,
    rewards: [
      '1 Vote Point',
      'Donator rank bonus points',
    ],
  },
  {
    id:       'RSPS_ORG',
    name:     'RSPS.org',
    tagline:  'RSPS Top List',
    icon:     '⚔️',
    /**
     * Karn's rsps.org listing (2026-11-28): https://rsps.org/server/karn/vote
     * Per rsps.org/tutorials/callback-documentation, `callback=` is echoed back verbatim on the
     * postback (GET /api/vote/callback/rspsorg) and `username=` pre-fills the name on their page.
     */
    buildUrl: (username) =>
      `https://rsps.org/server/karn/vote?callback=${encodeURIComponent(username)}&username=${encodeURIComponent(username)}`,
    // Matches VoteHandler.grantClaimedVotes (RSPS_ORG = +1).
    votePoints: 1,
    rewards: [
      '1 Vote Point',
      'Donator rank bonus points',
    ],
  },
  ...(RUNELIST_SERVER_ID ? [{
    id:       'RUNELIST',
    name:     'RuneList',
    tagline:  'RSPS Toplist',
    icon:     '📈',
    // https://runelist.io/toplist/server/{SERVER_ID}/{vote word}/{username}; the name comes back on RuneList's callback
    buildUrl: (username) =>
      `https://runelist.io/toplist/server/${RUNELIST_SERVER_ID}/${RUNELIST_VOTE_WORD}/${encodeURIComponent(username)}`,
    // Matches VoteHandler.grantClaimedVotes (RUNELIST = +1).
    votePoints: 1,
    rewards: [
      '1 Vote Point',
      'Donator rank bonus points',
    ],
  }] : []),
];

export default VOTE_SITES;
