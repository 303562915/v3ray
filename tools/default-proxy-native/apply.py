"""Apply the dashboard-only extension to pinned AndroidLibXrayLite and Xray sources."""
from pathlib import Path
import shutil
import sys

lib, xray = (Path(arg).resolve() for arg in sys.argv[1:])
sources = Path(__file__).resolve().parent


def replace(path, old, new):
    source = path.read_text(encoding="utf-8")
    if source.count(old) != 1:
        raise SystemExit(f"Unexpected pinned source in {path}: {old!r}")
    path.write_text(source.replace(old, new), encoding="utf-8")


dispatcher = xray / "app/dispatcher/default.go"
replace(dispatcher, "type DefaultDispatcher struct {", "type DefaultDispatcher struct {\n\tdefaultProxyTelemetry *DefaultProxyTelemetry")
replace(dispatcher, "\tisPickRoute := 0", "\tisPickRoute := 0\n\tvar dashboardRule string")
replace(dispatcher, "\t\t\t\tisPickRoute = 2", "\t\t\t\tisPickRoute = 2\n\t\t\t\tdashboardRule = route.GetRuleTag()")
replace(dispatcher, "\thandler.Dispatch(ctx, link)", "\tif t := d.defaultProxyTelemetry; t != nil && isProxyHandler(handler) {\n\t\tt.observe(ctx, ob, link, isPickRoute, dashboardRule, handler.Tag())\n\t}\n\thandler.Dispatch(ctx, link)")
handler = xray / "app/proxyman/outbound/handler.go"
replace(handler, '"github.com/xtls/xray-core/proxy"', '''"github.com/xtls/xray-core/proxy"
	"github.com/xtls/xray-core/proxy/blackhole"
	"github.com/xtls/xray-core/proxy/freedom"''')
replace(handler, "// Start implements common.Runnable.", '''// DashboardProxyOutbound classifies the actual handler, not a configurable tag.
func (h *Handler) DashboardProxyOutbound() bool {
	switch h.proxy.(type) {
	case nil, *freedom.Handler, *blackhole.Handler:
		return false
	default:
		return true
	}
}

// Start implements common.Runnable.''')
observatory = xray / "app/observatory/observer.go"
replace(observatory, '\t"github.com/xtls/xray-core/common"\n\t"github.com/xtls/xray-core/common/errors"', '\t"github.com/xtls/xray-core/app/dispatcher"\n\t"github.com/xtls/xray-core/common"\n\t"github.com/xtls/xray-core/common/errors"')
replace(observatory, '''		status.LastErrorReason = result.LastErrorReason
		status.Delay = 99999999
	}
}''', '''		status.LastErrorReason = result.LastErrorReason
		status.Delay = 99999999
	}
	dispatcher.DashboardTelemetryNoteProbe(outbound, result.Alive, result.Delay, result.LastErrorReason)
}''')
for name in ("telemetry.go", "telemetry_test.go"):
    shutil.copyfile(sources / name, dispatcher.with_name("dashboard_" + name))

router_config = xray / "app/router/config.go"
replace(
    router_config,
    '\tswitch strings.ToLower(br.Strategy) {\n\tcase "leastping":',
    '''\tswitch strings.ToLower(br.Strategy) {
\tcase "priority":
\t\treturn &Balancer{
\t\t\tselectors:   br.OutboundSelector,
\t\t\tstrategy:    &PriorityStrategy{},
\t\t\tfallbackTag: br.FallbackTag,
\t\t\tohm:         ohm,
\t\t}, nil
\tcase "leastping":''',
)
conf_router = xray / "infra/conf/router.go"
replace(
    conf_router,
    "case strategyRandom, strategyLeastLoad, strategyLeastPing, strategyRoundRobin:",
    "case strategyRandom, strategyLeastLoad, strategyLeastPing, strategyRoundRobin, strategyPriority:",
)
conf_strategy = xray / "infra/conf/router_strategy.go"
replace(
    conf_strategy,
    '\tstrategyLeastLoad  string = "leastload"',
    '\tstrategyLeastLoad  string = "leastload"\n\tstrategyPriority   string = "priority"',
)
replace(
    conf_strategy,
    '\tstrategyLeastLoad:  func() interface{} { return new(strategyLeastLoadConfig) },',
    '\tstrategyLeastLoad:  func() interface{} { return new(strategyLeastLoadConfig) },\n\tstrategyPriority:   func() interface{} { return new(strategyEmptyConfig) },',
)
for name in ("strategy_priority.go", "strategy_priority_test.go"):
    shutil.copyfile(sources / name, xray / "app/router" / name)

main = lib / "libv2ray_main.go"
replace(main, 'coreapplog "github.com/xtls/xray-core/app/log"', '"github.com/xtls/xray-core/app/dispatcher"\n\tcoreapplog "github.com/xtls/xray-core/app/log"')
replace(main, 'corestats "github.com/xtls/xray-core/features/stats"', '"github.com/xtls/xray-core/features/routing"\n\tcorestats "github.com/xtls/xray-core/features/stats"')
replace(main, "\tstatsManager    corestats.Manager", "\tstatsManager    corestats.Manager\n\tdashboardTraffic *dispatcher.DefaultProxyTelemetry")
replace(main, "\treturn x.doStartLoop(configContent)", "\treturn x.doStartLoop(configContent, false)")
replace(main, "// StopLoop safely", '''// StartLoopWithDashboardTraffic enables UID attribution only for a supported Android TUN.
func (x *CoreController) StartLoopWithDashboardTraffic(configContent string, tunFd int32) error {
	x.coreMutex.Lock()
	defer x.coreMutex.Unlock()
	if x.IsRunning {
		return nil
	}
	setEnvVariable(tunFdKey, strconv.Itoa(int(tunFd)))
	return x.doStartLoop(configContent, tunFd > 0)
}

// QueryDefaultProxyApps drains only the dashboard counters, independently of outbound stats.
func (x *CoreController) QueryDefaultProxyApps() string {
	x.coreMutex.Lock()
	defer x.coreMutex.Unlock()
	if x.dashboardTraffic == nil {
		return ""
	}
	return x.dashboardTraffic.Drain()
}

// QueryDefaultProxyEvents drains the switch/probe steps for the session log.
func (x *CoreController) QueryDefaultProxyEvents() string {
	x.coreMutex.Lock()
	defer x.coreMutex.Unlock()
	if x.dashboardTraffic == nil {
		return ""
	}
	return x.dashboardTraffic.DrainEvents()
}

// StopLoop safely''')
replace(main, "\tx.statsManager = nil", "\tx.statsManager = nil\n\tx.dashboardTraffic = nil")
replace(main, "doStartLoop(configContent string) error", "doStartLoop(configContent string, trackDashboard bool) error")
replace(main, "\tlog.Println(\"starting core...\")", '''	if trackDashboard {
		if d, ok := x.coreInstance.GetFeature(routing.DispatcherType()).(*dispatcher.DefaultDispatcher); ok {
			x.dashboardTraffic = d.EnableDefaultProxyTelemetry()
		}
	}

	log.Println("starting core...")''')
