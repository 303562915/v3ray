package com.v2ray.ang


object AppConfig {

    /** The application's package name. */
    const val ANG_PACKAGE = BuildConfig.APPLICATION_ID
    const val TAG = BuildConfig.APPLICATION_ID

    /** Directory names used in the app's file system. */
    const val DIR_ASSETS = "assets"

    const val WEBDAV_BACKUP_DIR = "backups"
    const val WEBDAV_BACKUP_FILE_NAME = "backup_ng.zip"

    /** Legacy configuration keys. */
    const val ANG_CONFIG = "ang_config"

    // Default subscription ID for ungrouped servers
    const val DEFAULT_SUBSCRIPTION_ID = "__default_subscription__"

    /** Preferences mapped to MMKV storage. */
    const val PREF_SNIFFING_ENABLED = "pref_sniffing_enabled"
    const val PREF_ROUTE_ONLY_ENABLED = "pref_route_only_enabled"
    const val PREF_PER_APP_PROXY = "pref_per_app_proxy"
    const val PREF_PER_APP_PROXY_SET = "pref_per_app_proxy_set"
    const val PREF_BYPASS_APPS = "pref_bypass_apps"
    const val PREF_LOCAL_DNS_ENABLED = "pref_local_dns_enabled"
    const val PREF_FAKE_DNS_ENABLED = "pref_fake_dns_enabled"
    const val PREF_APPEND_HTTP_PROXY = "pref_append_http_proxy"
    const val PREF_LOCAL_DNS_PORT = "pref_local_dns_port"
    const val PREF_VPN_DNS = "pref_vpn_dns"
    const val PREF_VPN_BYPASS_LAN = "pref_vpn_bypass_lan"
    const val PREF_VPN_INTERFACE_ADDRESS_CONFIG_INDEX = "pref_vpn_interface_address_config_index"
    const val PREF_VPN_MTU = "pref_vpn_mtu"
    const val PREF_ROUTING_DOMAIN_STRATEGY = "pref_routing_domain_strategy"
    const val PREF_ROUTING_RULESET = "pref_routing_ruleset"
    const val PREF_APP_POLICIES = "pref_app_policies"
    const val PREF_NODES_LIST_VIEW = "pref_nodes_list_view"
    const val PREF_NODES_CARD_DENSITY = "pref_nodes_card_density"
    const val PREF_NODES_STICKY_HEADER = "pref_nodes_sticky_header"
    const val PREF_NODES_DISPLAY_MODE = "pref_nodes_display_mode"
    const val PREF_HIDDEN_SERVER_GUIDS = "pref_hidden_server_guids"
    const val PREF_SHOW_HIDDEN_SERVERS = "pref_show_hidden_servers"
    const val PREF_HIDDEN_GROUP_IDS = "pref_hidden_group_ids"

    /**
     * Opt-in collection of the per-app proxy selection.
     *
     * [PREF_APP_LIST_COLLECT] is the user's consent switch and defaults to false: nothing leaves
     * the device until the user turns it on. [PREF_APP_LIST_APPWRITE_UPLOADED_SET] is the only
     * contribution history the collector reads; the retired ImageBed history keys stay in the
     * store on upgraded devices and are never consulted again.
     */
    const val PREF_APP_LIST_COLLECT = "pref_app_list_collect"
    /** Legacy ImageBed upload history; retained for compatibility but not used for Appwrite. */
    const val PREF_APP_LIST_UPLOADED_SET = "pref_app_list_uploaded_set"
    const val PREF_APP_LIST_APPWRITE_UPLOADED_SET = "pref_app_list_appwrite_uploaded_set"

    /**
     * Which of the three measurement buttons a group header shows. All default on; the TCPing one
     * is the least useful of the three (it proves the port only), so it is the first a user may
     * want to hide.
     */
    const val PREF_NODE_TEST_SHOW_TCP = "pref_node_test_show_tcp"
    const val PREF_NODE_TEST_SHOW_REAL = "pref_node_test_show_real"
    const val PREF_NODE_TEST_SHOW_PROBE = "pref_node_test_show_probe"

    /** Whether a node card shows the probed purity (cleanliness) chip. Default on. */
    const val PREF_NODE_SHOW_PURITY = "pref_node_show_purity"

    /** Node GUIDs the user marked as favorites. */
    const val PREF_FAVORITE_SERVER_GUIDS = "pref_favorite_server_guids"

    /** Whether a node card shows the masked address/port line. Default on. */
    const val PREF_NODE_SHOW_ADDRESS = "pref_node_show_address"

    /** Whether a node card shows the protocol type line (e.g. VLESS / tcp / tls). Default on. */
    const val PREF_NODE_SHOW_TYPE = "pref_node_show_type"

    /** Node card density values for [PREF_NODES_CARD_DENSITY]. */
    const val NODES_DENSITY_LOOSE = "loose"
    const val NODES_DENSITY_STANDARD = "standard"
    const val NODES_DENSITY_TIGHT = "tight"

    /** Node page display modes for [PREF_NODES_DISPLAY_MODE]. */
    const val NODES_DISPLAY_LIST = "list"
    const val NODES_DISPLAY_GRID = "grid"
    const val NODES_DISPLAY_WATERFALL = "waterfall"
    const val NODES_DISPLAY_TABS = "tabs"

    /**
     * One table per group: a name column plus the two measured columns (delay, speed) and nothing
     * else, so a long group can be scanned like a spreadsheet instead of read card by card.
     */
    const val NODES_DISPLAY_TABLE = "table"
    const val PREF_MUX_ENABLED = "pref_mux_enabled"
    const val PREF_MUX_CONCURRENCY = "pref_mux_concurrency"
    const val PREF_MUX_XUDP_CONCURRENCY = "pref_mux_xudp_concurrency"
    const val PREF_MUX_XUDP_QUIC = "pref_mux_xudp_quic"
    const val PREF_FRAGMENT_ENABLED = "pref_fragment_enabled"
    const val PREF_FRAGMENT_PACKETS = "pref_fragment_packets"
    const val PREF_FRAGMENT_LENGTH = "pref_fragment_length"
    const val PREF_FRAGMENT_INTERVAL = "pref_fragment_interval"
    const val PREF_FRAGMENT_MAXSPLIT = "pref_fragment_maxsplit"
    const val PREF_HYSTERIA_PORT_HOPPING_INTERVAL = "pref_hysteria_port_hopping_interval"
    const val PREF_OBSERVATORY_LEAST_PING_INTERVAL = "pref_observatory_least_ping_interval"
    const val PREF_OBSERVATORY_LEAST_LOAD_INTERVAL = "pref_observatory_least_load_interval"
    const val PREF_OBSERVATORY_LEAST_LOAD_METHOD = "pref_observatory_least_load_method"
    const val PREF_OBSERVATORY_LEAST_LOAD_SAMPLING = "pref_observatory_least_load_sampling"
    const val PREF_OBSERVATORY_LEAST_LOAD_TIMEOUT = "pref_observatory_least_load_timeout"
    const val PREF_POLICY_GROUP_DEFAULT_TYPE = "pref_policy_group_default_type"
    const val SUBSCRIPTION_UPDATE_TASK_NAME = "subscription_updater"
    const val SUBSCRIPTION_MIN_INTERVAL_MINUTES = 15L
    const val PREF_SPEED_ENABLED = "pref_speed_enabled"
    const val PREF_CONFIRM_REMOVE = "pref_confirm_remove"
    const val PREF_DOUBLE_COLUMN_DISPLAY = "pref_double_column_display"
    const val PREF_GROUP_ALL_DISPLAY = "pref_group_all_display"
    const val PREF_LANGUAGE = "pref_language"
    const val PREF_APP_LOCALE_MIGRATED = "pref_app_locale_migrated"
    const val PREF_UI_MODE_NIGHT = "pref_ui_mode_night"
    const val PREF_DYNAMIC_COLOR = "pref_dynamic_color"
    const val PREF_THEME_SEED_COLOR = "pref_theme_seed_color"
    const val PREF_PURE_BLACK = "pref_pure_black"

    /** Comma-joined ids of the home dashboard cards the user hid. Read once to migrate to the list below. */
    const val PREF_DASHBOARD_HIDDEN_CARDS = "pref_dashboard_hidden_cards"

    /** Comma-joined ids of the home dashboard cards that are shown. */
    const val PREF_DASHBOARD_VISIBLE_CARDS = "pref_dashboard_visible_cards"

    /** Comma-joined ids of the home dashboard cards in display order. */
    const val PREF_DASHBOARD_CARD_ORDER = "pref_dashboard_card_order"
    /**
     * Whether the bottom bar is a floating capsule or a docked full-width bar:
     * [DockStyle.FLOATING] / [DockStyle.DOCKED]. The old boolean below is migrated into it.
     */
    const val PREF_DOCK_STYLE = "pref_dock_style"

    /**
     * How much glass the floating bar draws: [LiquidGlass.NONE] / [LiquidGlass.STANDARD] /
     * [LiquidGlass.ULTRA].
     */
    const val PREF_LIQUID_GLASS = "pref_liquid_glass"

    /** The pre-[PREF_LIQUID_GLASS] on/off switch, kept so an existing choice survives the upgrade. */
    const val PREF_GLASS_BOTTOM_BAR = "pref_glass_bottom_bar"

    /** Comma-joined ARGB values of the accents the user added to the theme page. */
    const val PREF_THEME_CUSTOM_ACCENTS = "pref_theme_custom_accents"

    /** How the accents are turned into a scheme: `vivid`, `soft` or `monochrome`. */
    const val PREF_COLOR_STYLE = "pref_color_style"

    /** How a tab change animates: `slide` or `fade`. */
    const val PREF_TAB_ANIMATION = "pref_tab_animation"

    /** How a back navigation animates: `slide` or `fade`. */
    const val PREF_BACK_ANIMATION = "pref_back_animation"

    /** Whether the app's text is drawn larger or smaller than the system size. */
    const val PREF_TEXT_SCALE_ENABLED = "pref_text_scale_enabled"

    /** The multiplier stored by [PREF_TEXT_SCALE_ENABLED]; 1.0 is the system size. */
    const val PREF_TEXT_SCALE_VALUE = "pref_text_scale_value"
    const val PREF_USE_SHIZUKU_INSTALL = "pref_use_shizuku_install"

    /**
     * Which channel may install updates silently: off, auto, shizuku, root.
     *
     * `auto`（首装默认）按 root → shizuku → 系统安装器的顺序自己试，界面上没有对应选项；
     * 其余三个值就是界面上能选的那三项。
     */
    const val PREF_SILENT_INSTALL_ROUTE = "pref_silent_install_route"
    const val INSTALL_ROUTE_OFF = "off"
    const val INSTALL_ROUTE_AUTO = "auto"
    const val INSTALL_ROUTE_SHIZUKU = "shizuku"
    const val INSTALL_ROUTE_ROOT = "root"

    /** Hours between automatic update checks; 0 turns the background check off. */
    const val PREF_AUTO_CHECK_UPDATE_HOURS = "pref_auto_check_update_hours"

    /** When the last automatic check ran, so a relaunch inside the window does not ask again. */
    const val PREF_LAST_AUTO_CHECK_AT = "pref_last_auto_check_at"

    /** Version the last automatic check found, empty when there was nothing newer. */
    const val PREF_UPDATE_AVAILABLE = "pref_update_available"
    const val PREF_IPV6_ENABLED = "pref_ipv6_enabled"
    const val PREF_PREFER_IPV6 = "pref_prefer_ipv6"
    const val PREF_PROXY_SHARING = "pref_proxy_sharing_enabled"

    /** Suppresses the unencrypted-node start warning; the node is still started either way. */
    const val PREF_IGNORE_INSECURE_NODE_WARNING = "pref_ignore_insecure_node_warning"
    const val PREF_ENABLE_LOCAL_PROXY = "pref_enable_local_proxy"
    const val PREF_SOCKS_PORT = "pref_socks_port"
    const val PREF_DYNAMIC_SOCKS_PORT = "pref_dynamic_socks_port"
    const val PREF_RUNTIME_SOCKS_PORT = "pref_runtime_socks_port"
    const val PREF_SOCKS_USERNAME = "pref_socks_username"
    const val PREF_SOCKS_PASSWORD = "pref_socks_password"
    const val PREF_SOCKS_ENABLE_UDP = "pref_socks_enable_udp"
    const val PREF_REMOTE_DNS = "pref_remote_dns"
    const val PREF_DOMESTIC_DNS = "pref_domestic_dns"
    const val PREF_DNS_VALIDATE_REGION = "pref_dns_validate_region"
    const val PREF_DNS_HOSTS = "pref_dns_hosts"
    const val PREF_DNS_PARALLEL_QUERY = "pref_dns_parallel_query"
    const val PREF_DNS_SERVE_STALE = "pref_dns_serve_stale"
    const val PREF_DELAY_TEST_URL = "pref_delay_test_url"
    const val PREF_SPEED_TEST_URL = "pref_speed_test_url"
    const val PREF_IP_API_URL = "pref_ip_api_url"
    const val PREF_LOGLEVEL = "pref_core_loglevel"
    const val PREF_OUTBOUND_DOMAIN_RESOLVE_METHOD = "pref_outbound_domain_resolve_method"
    const val PREF_MODE = "pref_mode"
    const val PREF_ROOT_MODE_ENABLE = "pref_root_mode_enabled"
    const val PREF_ROOT_LAN_SHARING = "pref_root_lan_sharing"
    const val PREF_IS_BOOTED = "pref_is_booted"

    /** What to do with the UI once the service starts: keep it, or exit the process. */
    const val PREF_RELEASE_UI_ON_CONNECT = "pref_release_ui_on_connect"

    /** [PREF_RELEASE_UI_ON_CONNECT] values. */
    const val RELEASE_UI_OFF = "off"
    const val RELEASE_UI_EXIT = "exit"

    /** When the system ends the app or core process, let Android restore the runtime. */
    const val PREF_KERNEL_AUTO_RESTORE = "pref_kernel_auto_restore"
    /** Transient crash-recovery state shared by the UI and daemon processes. */
    const val PREF_APP_RESTART_ATTEMPTS = "pref_app_restart_attempts"
    const val PREF_APP_RESTART_WINDOW_START = "pref_app_restart_window_start"
    const val PREF_APP_RESTART_LAST_ATTEMPT = "pref_app_restart_last_attempt"
    /** User marked background keep-alive as done manually, when the vendor battery page isn't read by the API. */
    const val PREF_BATTERY_OPTIMIZATION_MANUALLY_DONE = "pref_battery_optimization_manually_done"
    const val PREF_CHECK_UPDATE_PRE_RELEASE = "pref_check_update_pre_release"

    /**
     * Automatic updates: poll while the app is on screen, download a newer dev build and install it.
     *
     * The switch answers "do any of this without being asked"; the poll itself only runs on the dev
     * channel (see [PREF_CHECK_UPDATE_PRE_RELEASE]), the same split the reference project uses —
     * a stable-channel user gets the "new version available" row and decides.
     */
    const val PREF_AUTO_UPDATE = "pref_auto_update"

    /** With auto-update on, hold a downloaded package until the user taps "install". */
    const val PREF_CONFIRM_INSTALL = "pref_confirm_install"

    /**
     * The release label whose automatic install already failed on this phone.
     *
     * The next launch must not download and try the same build again: it says so once and leaves the
     * manual retry on the update screen. Empty means nothing is held back.
     */
    const val PREF_UPDATE_SKIPPED_VERSION = "pref_update_skipped_version"

    /**
     * Per-release count of "the runtime was not ready" install failures, one `label=count` per line.
     *
     * Kept across processes because the failing install ends by handing the APK to the system
     * installer, which closes this app — an in-memory counter would reset itself every time.
     */
    const val PREF_UPDATE_INSTALL_FAILURES = "pref_update_install_failures"

    /** 关于页那张「最近更新」展开没展开；出厂折叠，重进这一页还是上次选的样子。 */
    const val PREF_UPDATE_HISTORY_EXPANDED = "pref_update_history_expanded"

    /**
     * 静默安装全失败之后，把包装给谁。
     *
     * `auto` 走系统安装器（静默通道失败后的默认回退）；`system` 永远走系统安装器。
     * `installer_x` 已从通道列表下线，只作为存量值保留，读到时归一回 `auto`
     * （见 [com.v2ray.ang.handler.UpdatePolicy.migrateLegacyInstallerChoice]）。
     */
    const val PREF_INSTALLER = "pref_installer"
    const val INSTALLER_AUTO = "auto"
    const val INSTALLER_SYSTEM = "system"
    const val INSTALLER_X = "installer_x"
    const val PREF_GEO_FILES_SOURCES = "pref_geo_files_sources"
    const val PREF_USE_HEV_TUNNEL = "pref_use_hev_tunnel_v2"
    const val PREF_HEV_TUNNEL_LOGLEVEL = "pref_hev_tunnel_loglevel"
    const val PREF_HEV_TUNNEL_RW_TIMEOUT = "pref_hev_tunnel_rw_timeout_v2"
    const val PREF_UPDATE_SUBSCRIPTION = "pref_update_subscription"
    const val PREF_AUTO_TEST_AFTER_UPDATE_SUBSCRIPTION = "pref_auto_test_after_update_subscription"
    const val PREF_AUTO_REMOVE_INVALID_AFTER_TEST = "pref_auto_remove_invalid_after_test"
    const val PREF_AUTO_SORT_AFTER_TEST = "pref_auto_sort_after_test"
    const val PREF_REAL_PING_CONCURRENCY = "pref_real_ping_concurrency"

    /**
     * Subscription node filtering: the switch ([PREF_SUB_NOTICE_FILTER], kept for existing installs) plus the editable
     * rule list stored as JSON under [PREF_NODE_FILTER_RULES]. [PREF_SUB_NOTICE_FILTER_WORDS] is the legacy keyword
     * string; it is only read once to migrate the user's old keywords into one rule.
     */
    const val PREF_SUB_NOTICE_FILTER = "pref_sub_notice_filter"
    const val PREF_SUB_NOTICE_FILTER_WORDS = "pref_sub_notice_filter_words"
    const val PREF_NODE_FILTER_RULES = "pref_node_filter_rules"

    /** Cache keys. */
    const val CACHE_SUBSCRIPTION_ID = "cache_subscription_id"

    /** Protocol identifiers. */
    const val PROTOCOL_FREEDOM = "freedom"

    /** Broadcast actions. */
    const val BROADCAST_ACTION_SERVICE = "$ANG_PACKAGE.action.service"
    const val BROADCAST_ACTION_ACTIVITY = "$ANG_PACKAGE.action.activity"
    const val BROADCAST_ACTION_WIDGET_CLICK = "$ANG_PACKAGE.action.widget.click"

    /** Intent extras. */
    const val EXTRA_REFRESH_AFTER_IMPORT = "$ANG_PACKAGE.extra.REFRESH_AFTER_IMPORT"

    /** Tasker extras. */
    const val TASKER_EXTRA_BUNDLE = "com.twofortyfouram.locale.intent.extra.BUNDLE"
    const val TASKER_EXTRA_STRING_BLURB = "com.twofortyfouram.locale.intent.extra.BLURB"
    const val TASKER_EXTRA_BUNDLE_SWITCH = "tasker_extra_bundle_switch"
    const val TASKER_EXTRA_BUNDLE_GUID = "tasker_extra_bundle_guid"
    const val TASKER_DEFAULT_GUID = "Default"

    /** Tags for different proxy modes. */
    const val TAG_PROXY = "proxy"
    const val TAG_DIRECT = "direct"
    const val TAG_BLOCKED = "block"
    const val TAG_FRAGMENT = "fragment"
    const val TAG_DNS = "dns-module"
    const val TAG_DOMESTIC_DNS = "domestic-dns"
    const val TAG_BALANCER = "balancer-main"
    const val TAG_BALANCER_PRE = "balancer"

    /**
     * Prefix of the outbound copy one app policy gets.
     *
     * The core counts traffic per outbound, so two policies pointing at the same node would share
     * one counter and no page could say which app is using the link. Each enabled policy therefore
     * gets its own copy under `<prefix>-<policy id>` (a group copy puts its members under
     * `<prefix>-<policy id>-…`), and the dashboard reads that name.
     */
    const val TAG_APP_POLICY_PREFIX = "apppolicy"

    /** Network-related constants. */
    const val UPLINK = "uplink"
    const val DOWNLINK = "downlink"

    /** URLs for various resources. */
    const val GITHUB_URL = "https://github.com"
    const val GITHUB_RAW_URL = "https://raw.githubusercontent.com"
    const val GITHUB_DOWNLOAD_URL = "$GITHUB_URL/%s/releases/latest/download"

    /**
     * Self-hosted distribution channel.
     *
     * Update checks, release assets and in-app update downloads all read from this
     * repository. Change these three constants to move the whole channel.
     */
    const val APP_REPO_OWNER = "303562915"
    const val APP_REPO_NAME = "v3ray"
    const val APP_REPO_BRANCH = "master"

    const val ANDROID_PACKAGE_NAME_LIST_URL = "$GITHUB_RAW_URL/2dust/androidpackagenamelist/master/proxy.txt"

    /** Public image-bed base retained for the rolling update manifest mirror. */
    const val APP_IMAGEBED_BASE = "https://cloudflare-imgbed-erh.pages.dev"

    /** Appwrite public execution endpoint; execution access is limited by server-side validation. */
    const val APP_LIST_COLLECT_UPLOAD_URL =
        "https://sgp.cloud.appwrite.io/v1/functions/app-list-contributor/executions"
    const val APP_LIST_COLLECT_PROJECT_ID = "v3ray-app-list"
    const val APP_LIST_PUBLIC_ROWS_URL =
        "https://sgp.cloud.appwrite.io/v1/tablesdb/app-list/tables/packages/rows"

    /**
     * Cloud backup sharing, kept on the same Appwrite instance and project as the public package
     * list. A share is one row in [BACKUP_CLOUD_TABLE_ID] naming a file in [BACKUP_CLOUD_BUCKET_ID];
     * the six-digit code in the row is the only thing the receiving device needs.
     *
     * The free plan allows a single database, so this shares the existing [BACKUP_CLOUD_DATABASE_ID]
     * instead of owning one. Both the table and the bucket need anonymous create/read/delete,
     * otherwise the app can only report that the cloud is not set up yet.
     */
    const val BACKUP_CLOUD_BASE_URL = "https://sgp.cloud.appwrite.io/v1"
    const val BACKUP_CLOUD_PROJECT_ID = "v3ray-app-list"
    const val BACKUP_CLOUD_DATABASE_ID = "app-list"
    const val BACKUP_CLOUD_TABLE_ID = "backup-shares"
    const val BACKUP_CLOUD_BUCKET_ID = "backup-share"

    /** Random per-install id, so the share list can show only this device's uploads. */
    const val PREF_BACKUP_CLOUD_DEVICE_ID = "pref_backup_cloud_device_id"

    const val APP_URL = "$GITHUB_URL/$APP_REPO_OWNER/$APP_REPO_NAME"
    const val APP_API_URL = "https://api.github.com/repos/$APP_REPO_OWNER/$APP_REPO_NAME/releases"
    const val APP_ISSUES_URL = "$APP_URL/issues"

    /** The gh-pages download page that reads the same update manifest the app does. */
    const val APP_DOWNLOAD_PAGE_URL = "https://$APP_REPO_OWNER.github.io/$APP_REPO_NAME/"
    const val APP_WIKI_MODE = "$APP_URL/wiki/Mode"
    const val APP_PRIVACY_POLICY = "$GITHUB_RAW_URL/$APP_REPO_OWNER/$APP_REPO_NAME/$APP_REPO_BRANCH/CR.md"

    /**
     * Update mirrors: an image bed first, GitHub second.
     *
     * The image bed is a self-hosted `cloudflare-imgbed` deployment (the maintainer's existing
     * instance, shared with the other apps). Reads are public and need no auth; uploads are done
     * by CI with the anonymous upload token. `update.json` is the rolling dev manifest written by
     * `.github/workflows/build.yml`; the copy under `site/` is only a mirror for when the image
     * bed is unreachable.
     */
    const val APP_IMAGEBED_ROOT = "v3ray"
    const val APP_IMAGEBED_FILE_URL = "$APP_IMAGEBED_BASE/file/$APP_IMAGEBED_ROOT"
    const val APP_UPDATE_MANIFEST_URL = "$APP_IMAGEBED_FILE_URL/update.json"

    /**
     * The same manifest served from the gh-pages static site (the download page's own host, with
     * the Pages CDN). This is the authoritative copy the app checks first: every push republishes
     * it, it has no API quota and it answers faster than the image bed. The image bed stays a
     * download mirror plus a fallback for when GitHub's hosts are unreachable.
     */
    const val APP_UPDATE_MANIFEST_MIRROR_URL = "https://$APP_REPO_OWNER.github.io/$APP_REPO_NAME/update.json"
    const val APP_UPDATE_PAGE_URL = "https://$APP_REPO_OWNER.github.io/$APP_REPO_NAME/"

    /** Rolling dev release tag; GitHub keeps it as a prerelease so `releases/latest` stays stable. */
    const val APP_UPDATE_DEV_TAG = "dev"

    /** No upstream promotion page in this distribution. */
    const val APP_PROMOTION_URL = ""
    const val TG_CHANNEL_URL = "https://t.me/github_2dust"
    const val DELAY_TEST_URL = "https://www.gstatic.com/generate_204"
    const val DELAY_TEST_URL2 = "https://www.google.com/generate_204"

    /**
     * Second delay target, tried once when the default one fails. A node that cannot reach
     * gstatic is not necessarily dead, and reporting it as -1 from a single target says more about
     * that target's reachability than about the node.
     */
    const val DELAY_TEST_URL_BACKUP = "https://cp.cloudflare.com/generate_204"
    const val OBSERVATORY_LEAST_PING_INTERVAL = "3m"
    const val OBSERVATORY_LEAST_LOAD_INTERVAL = "5m"
    const val OBSERVATORY_LEAST_LOAD_METHOD = "HEAD"
    const val OBSERVATORY_LEAST_LOAD_SAMPLING = "2"
    const val OBSERVATORY_LEAST_LOAD_TIMEOUT = "30s"

    //    const val IP_API_URL = "https://speed.cloudflare.com/meta"
    const val IP_API_URL = "https://api.ip.sb/geoip"

    /**
     * Exit-lookup endpoints, tried in order.
     *
     * One responder is not enough: these are free services, so any of them can answer 429/5xx from
     * a busy node or be unreachable from the exit being measured. The backups answer with the same
     * facts in different shapes — `ipinfo.io` sends an ISO code plus an org, `api.ipapi.is` sends the
     * address, a country name and the ASN. A user-set `PREF_IP_API_URL` replaces this list, so a
     * private endpoint is never mixed with the public ones.
     */
    val IP_API_URLS = listOf(
        IP_API_URL,
        "https://ipinfo.io/json",
        "https://api.ipapi.is/",
    )

    /**
     * Tells a residential exit from a datacenter one. The address is appended, so this must end with
     * the query parameter name.
     */
    const val IP_QUALITY_API_URL = "https://api.ipapi.is/?q="

    /** Default download target; the actual user choice is persisted under [PREF_SPEED_TEST_URL]. */
    const val PROBE_SPEED_URL = "https://speed.cloudflare.com/__down?bytes=50000000"

    /** Speed-test file choices based on v2rayN fe6061c (2026-12-17); each stream retries them in order. */
    val SPEED_TEST_URLS = listOf(
        "https://cachefly.cachefly.net/50mb.test",
        "https://cachefly.cachefly.net/100mb.test",
        "https://cachefly.cachefly.net/1mb.test",
        "https://cachefly.cachefly.net/10mb.test",
        "https://speed.cloudflare.com/__down?bytes=10000000",
        "https://speed.cloudflare.com/__down?bytes=50000000",
        "https://speed.cloudflare.com/__down?bytes=99999999",
    )

    /** Real-connection delay URL choices from v2rayN. */
    val DELAY_TEST_URLS = listOf(
        "https://www.google.com/generate_204",
        "https://www.youtube.com/generate_204",
        "https://www.googlevideo.com/generate_204",
        "https://www.gstatic.com/generate_204",
        "https://www.apple.com/library/test/success.html",
        "http://www.msftconnecttest.com/connecttest.txt",
    )

    /**
     * Download targets, tried in order until one answers.
     *
     * A node that clears [PROBE_DEEP_THRESHOLD_MBPS] or fills its quick-stage budget is measured
     * again with the deep budget, because a short sample of a fast line is dominated by ramp-up.
     */
    val SPEED_TEST_URLS_QUICK = SPEED_TEST_URLS
    val SPEED_TEST_URLS_DEEP = SPEED_TEST_URLS

    /** A node faster than this in the quick stage gets the deep stage as well (Mbit/s). */
    const val PROBE_DEEP_THRESHOLD_MBPS = 20.0

    /** DNS server addresses. */
    const val DNS_PROXY = "https://cloudflare-dns.com/dns-query"
    const val DNS_DIRECT = "223.5.5.5"
    const val DNS_VPN = "1.1.1.1"
    const val GEOSITE_PRIVATE = "geosite:private"
    const val GEOSITE_CN = "geosite:cn"
    const val GEOIP_PRIVATE = "geoip:private"
    const val GEOIP_CN = "geoip:cn"

    /** Geo data file names. */
    const val GEOSITE_DAT = "geosite.dat"
    const val GEOIP_DAT = "geoip.dat"
    const val GEOIP_ONLY_CN_PRIVATE_DAT = "geoip-only-cn-private.dat"
    const val GEOIP_ONLY_CN_PRIVATE_URL = "$GITHUB_RAW_URL/Loyalsoldier/geoip/release/$GEOIP_ONLY_CN_PRIVATE_DAT"

    /** Ports and addresses for various services. */
    const val PORT_LOCAL_DNS = "10853"
    const val PORT_SOCKS = "10808"
    const val WIREGUARD_LOCAL_ADDRESS_V4 = "172.16.0.2/32"
    const val WIREGUARD_LOCAL_ADDRESS_V6 = "2606:4700:110:8f81:d551:a0:532e:a2b3/128"
    const val WIREGUARD_LOCAL_MTU = "1420"
    const val WIREGUARD_LOCAL_REMOTE_DNS = "1.1.1.1,1.0.0.1,2606:4700:4700::1111,2606:4700:4700::1001"
    const val MASQUE_LOCAL_ADDRESS_V4 = "172.16.0.2/32"
    const val MASQUE_LOCAL_ADDRESS_V6 = "2606:4700:110:8a36::2/128"
    const val MASQUE_LOCAL_REMOTE_DNS = "1.1.1.1,1.0.0.1,2606:4700:4700::1111,2606:4700:4700::1001"

    const val LOOPBACK = "127.0.0.1"

    /** Shared defaults for settings shown in the UI and consumed by config generation. */
    const val DEFAULT_SOCKS_ENABLE_UDP = true
    const val DEFAULT_OUTBOUND_DOMAIN_RESOLVE_METHOD = "1"
    const val DEFAULT_VPN_BYPASS_LAN = "1"
    const val DEFAULT_HEV_TUNNEL_LOGLEVEL = "warn"
    const val DEFAULT_MUX_XUDP_CONCURRENCY = "8"

    /** Message constants for communication. */
    const val MSG_REGISTER_CLIENT = 1
    const val MSG_STATE_RUNNING = 11
    const val MSG_STATE_NOT_RUNNING = 12
    const val MSG_UNREGISTER_CLIENT = 2
    const val MSG_STATE_START = 3
    const val MSG_STATE_START_SUCCESS = 31
    const val MSG_STATE_START_FAILURE = 32
    const val MSG_STATE_STOP = 4
    const val MSG_STATE_STOP_SUCCESS = 41
    const val MSG_STATE_RESTART = 5
    /** Flips the core between running and stopped; the daemon resolves the current state. */
    const val MSG_STATE_TOGGLE = 13
    const val MSG_MEASURE_DELAY = 6
    const val MSG_MEASURE_DELAY_RESULT = 61
    const val MSG_MEASURE_DELAY_CANCEL = 62
    const val MSG_MEASURE_CONFIG_START = 7
    const val MSG_MEASURE_CONFIG_CANCEL = 71
    const val MSG_MEASURE_CONFIG_SUCCESS = 72
    const val MSG_MEASURE_CONFIG_NOTIFY = 73
    const val MSG_MEASURE_CONFIG_FINISH = 74

    const val MSG_SUB_UPDATE_START = 8
    const val MSG_SUB_UPDATE_CANCEL = 81
    const val MSG_SUB_UPDATE_RESULT = 82
    const val MSG_SUB_UPDATE_COMPLETE = 83

    /**
     * One-second traffic sample pushed from the `:daemon` process. The core counter can only be read
     * there, and it resets on every read, so the daemon samples once and the UI listens.
     */
    const val MSG_TRAFFIC_STATS = 9

    /** Notification channel IDs and names. */
    // Use a new ID because Android does not let an app raise an existing channel's importance.
    const val RAY_NG_CHANNEL_ID = "CORE_M_CH_ID_V2"

    /** Protocols Scheme **/
    const val VMESS = "vmess://"
    const val CUSTOM = ""
    const val SHADOWSOCKS = "ss://"
    const val SOCKS = "socks://"
    const val SOCKS4 = "socks4://"
    const val SOCKS5 = "socks5://"
    const val HTTP = "http://"
    const val VLESS = "vless://"
    const val TROJAN = "trojan://"
    const val WIREGUARD = "wireguard://"
    const val TUIC = "tuic://"
    const val HYSTERIA = "hysteria://"
    const val HYSTERIA2 = "hysteria2://"
    const val MASQUE = "masque://"
    const val HY2 = "hy2://"
    const val V2RAYNFMTS = "v2rayn://"

    /** Give a good name to this, IDK*/
    const val VPN = "VPN"
    const val VPN_MTU = 1500

    /** Root (system-wide) mode runtime constants. */
    const val ROOT_RUNTIME_DIR = "sys_cache"
    const val ROOT_IPTABLES_CHAIN = "CORE_FILTER"
    const val ROOT_FWMARK = 255            // defensive RETURN tag; hev's only upstream socket is loopback (already bypassed)
    const val ROOT_MARK_ROUTE = 1          // packets we want pushed into the tun device
    const val ROOT_DNS_TETHER_UID = 1052   // AID_DNS_TETHER: netd forwards hotspot clients' DNS under this uid
    const val ROOT_ROUTE_TABLE = 2024
    const val ROOT_RULE_PRIORITY = 1000
    const val ROOT_TUN_NAME = "utun7788"
    const val ROOT_TUN_ADDR_V4 = "198.18.0.1/15"
    const val ROOT_TUN_ADDR_V6 = "fdfe:dcba:9876::1/64"

    // hev-socks5-tunnel run as a standalone root binary (reuses the same project already
    // bundled for the VPN hev path; distinct filename from the JNI lib to avoid collision).
    const val ROOT_TUN2SOCKS_BIN = "libhevsockstun.so"
    const val ROOT_FWD_CHAIN = "CORE_FWD"   // FORWARD chain for LAN/tethering sharing
    const val ROOT_DNS_CHAIN = "CORE_DNS"   // nat chain for tethered-client DNS DNAT
    const val ROOT_DNS_OUT_CHAIN = "CORE_DNS_OUT"  // nat chain for device DNS DNAT (root mode)
    const val ROOT_V6_CHAIN = "CORE6_FILTER"       // ip6tables filter/OUTPUT chain: blackhole native IPv6 when it isn't tunneled
    const val ROOT_V6_FWD_CHAIN = "CORE6_FWD" // ip6tables FORWARD chain: route or reject tethered clients' native IPv6
    const val ROOT_V6_PRE_CHAIN = "CORE6_PRE" // ip6tables mangle/PREROUTING chain: mark forwarded clients' IPv6 into the tun
    const val ROOT_LAN_DNS = "1.1.1.1"          // fallback resolver for tethered clients when no plain-IPv4 DNS is configured
    const val ROOT_OOM_SCORE = "-1000"          // oom_score_adj that makes the LMK never kill us

    /** hev-sock5-tunnel read-write-timeout value */
    const val HEVTUN_RW_TIMEOUT = "300,60"

    // Google API rule constants
    const val GOOGLEAPIS_CN_DOMAIN = "domain:googleapis.cn"
    const val GOOGLEAPIS_COM_DOMAIN = "googleapis.com"

    // Android Private DNS constants
    const val DNS_ALIDNS_DOMAIN = "dns.alidns.com"
    const val DNS_CISCO_SSE_DOMAIN = "dns.sse.cisco.com"
    const val DNS_CISCO_UMBRELLA_DOMAIN = "dns.umbrella.com"
    const val DNS_CLOUDFLARE_ONE_DOMAIN = "one.one.one.one"
    const val DNS_CLOUDFLARE_ONEDOT_DNS_DOMAIN = "1dot1dot1dot1.cloudflare-dns.com"
    const val DNS_CLOUDFLARE_DNS_COM_DOMAIN = "dns.cloudflare.com"
    const val DNS_CLOUDFLARE_DNS_DOMAIN = "cloudflare-dns.com"
    const val DNS_CLOUDFLARE_WARP_DOMAIN = "engage.cloudflareclient.com"
    const val DNS_DNSPOD_DOH_DOMAIN = "doh.pub"
    const val DNS_DNSPOD_DOT_DOMAIN = "dot.pub"
    const val DNS_GOOGLE_DOMAIN = "dns.google"
    const val DNS_QUAD9_DOMAIN = "dns.quad9.net"
    const val DNS_SB_DOMAIN = "dns.sb"
    const val DNS_YANDEX_DOMAIN = "common.dot.dns.yandex.net"

    const val DEFAULT_PORT = 443
    const val DEFAULT_SECURITY = "auto"
    const val DEFAULT_LEVEL = 8
    const val DEFAULT_NETWORK = "tcp"
    const val TLS = "tls"
    const val REALITY = "reality"
    const val HEADER_TYPE_HTTP = "http"

    /** Default storage service of the Xray-core xdrive transport ("service" field). */
    const val XDRIVE_SERVICE_GOOGLE_DRIVE = "google-drive"

    const val UNIDENTIFIED_PACKAGE = "__unknown_app__"

    val DNS_ALIDNS_ADDRESSES = arrayListOf("223.5.5.5", "223.6.6.6", "2400:3200::1", "2400:3200:baba::1")
    val DNS_CISCO_SSE_ADDRESSES = arrayListOf("208.67.220.220", "208.67.222.222", "2620:119:35::35", "2620:119:53::53")
    val DNS_CISCO_UMBRELLA_ADDRESSES = arrayListOf("208.67.220.220", "208.67.222.222", "2620:119:35::35", "2620:119:53::53")
    val DNS_CLOUDFLARE_ONE_ADDRESSES = arrayListOf("1.1.1.1", "1.0.0.1", "2606:4700:4700::1111", "2606:4700:4700::1001")
    val DNS_CLOUDFLARE_ONEDOT_DNS_ADDRESSES = arrayListOf("1.1.1.1", "1.0.0.1", "2606:4700:4700::1111", "2606:4700:4700::1001")
    val DNS_CLOUDFLARE_DNS_COM_ADDRESSES = arrayListOf("162.159.61.8", "172.64.41.8", "2a06:98c1:52::8", "2803:f800:53::8")
    val DNS_CLOUDFLARE_DNS_ADDRESSES = arrayListOf("104.16.248.249", "104.16.249.249", "2606:4700::6810:f8f9", "2606:4700::6810:f9f9")
    val DNS_CLOUDFLARE_WARP_ADDRESSES = arrayListOf("162.159.192.1", "2606:4700:d0::a29f:c001")
    val DNS_DNSPOD_DOH_ADDRESSES = arrayListOf("1.12.12.12", "120.53.53.53")
    val DNS_DNSPOD_DOT_ADDRESSES = arrayListOf("1.12.12.12", "120.53.53.53")
    val DNS_GOOGLE_ADDRESSES = arrayListOf("8.8.8.8", "8.8.4.4", "2001:4860:4860::8888", "2001:4860:4860::8844")
    val DNS_QUAD9_ADDRESSES = arrayListOf("9.9.9.9", "149.112.112.112", "2620:fe::fe", "2620:fe::9")
    val DNS_SB_ADDRESSES = arrayListOf("45.11.45.11", "185.222.222.222", "2a09::", "2a11::")
    val DNS_YANDEX_ADDRESSES = arrayListOf("77.88.8.8", "77.88.8.1", "2a02:6b8::feed:0ff", "2a02:6b8:0:1::feed:0ff")

    //minimum list https://serverfault.com/a/304791
    val ROUTED_IP_LIST = arrayListOf(
        "0.0.0.0/5",
        "8.0.0.0/7",
        "11.0.0.0/8",
        "12.0.0.0/6",
        "16.0.0.0/4",
        "32.0.0.0/3",
        "64.0.0.0/2",
        "128.0.0.0/3",
        "160.0.0.0/5",
        "168.0.0.0/6",
        "172.0.0.0/12",
        "172.32.0.0/11",
        "172.64.0.0/10",
        "172.128.0.0/9",
        "173.0.0.0/8",
        "174.0.0.0/7",
        "176.0.0.0/4",
        "192.0.0.0/9",
        "192.128.0.0/11",
        "192.160.0.0/13",
        "192.169.0.0/16",
        "192.170.0.0/15",
        "192.172.0.0/14",
        "192.176.0.0/12",
        "192.192.0.0/10",
        "193.0.0.0/8",
        "194.0.0.0/7",
        "196.0.0.0/6",
        "200.0.0.0/5",
        "208.0.0.0/4",
        "240.0.0.0/4"
    )

    val PRIVATE_IP_LIST = arrayListOf(
        "0.0.0.0/8",
        "10.0.0.0/8",
        "127.0.0.0/8",
        "172.16.0.0/12",
        "192.168.0.0/16",
        "169.254.0.0/16",
        "224.0.0.0/4"
    )

    val GEO_FILES_SOURCES = arrayListOf(
        "Loyalsoldier/v2ray-rules-dat",
        "runetfreedom/russia-v2ray-rules-dat",
        "Chocolate4U/Iran-v2ray-rules"
    )

    val BUILTIN_OUTBOUND_TAGS = setOf(
        TAG_PROXY,
        TAG_DIRECT,
        TAG_BLOCKED,
    )

    val OBSERVATORY_DURATION_PATTERN = Regex("""[1-9]\d*(ms|s|m|h)""")
}
