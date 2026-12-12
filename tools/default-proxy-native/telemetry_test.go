package dispatcher

import (
	"encoding/json"
	"testing"
	"time"
)

func TestDashboardDefaultRouteClassification(t *testing.T) {
	for _, tc := range []struct {
		pick int
		rule, tag string
		want bool
	}{
		{0, "", "proxy", true},
		{0, "", "direct", false},
		{1, "", "proxy", false},
		{2, "explicit-app", "proxy", false},
		{2, "explicit-app", "proxy-proxy-1-node", false},
		{2, "v3ray.dashboard.default-app-3", "apppolicy-youtube-1-node", true},
		{2, "v3ray.dashboard.default-app-3", "direct", false},
		{2, defaultProxyDashboardRule, "proxy-proxy-1-node", true},
		{2, defaultProxyDashboardRule, "direct", false},
		{2, defaultProxyDashboardRule, "block", false},
		{2, defaultProxyDashboardRule, "", false},
	} {
		if isDefaultProxyRoute(tc.pick, tc.rule, tc.tag) != tc.want {
			t.Errorf("unexpected classification for %+v", tc)
		}
	}
	for _, tc := range []struct {
		rule, tag, want string
	}{
		{"v3ray.dashboard.default-app-3-policy-a-b", "apppolicy-policy", "policy-a-b"},
		{"v3ray.dashboard.policy-app-8-policy-c", "apppolicy-policy", "policy-c"},
		{"v3ray.dashboard.policy-app-8-policy-c", "direct", ""},
		{"explicit-app", "apppolicy-policy", ""},
	} {
		got := classifyDashboardProxyRoute(2, tc.rule, tc.tag)
		if got.policyID != tc.want { t.Errorf("policy for %q = %q, want %q", tc.rule, got.policyID, tc.want) }
	}
}

func TestDashboardTrafficDrainUsesIndependentUIDCounters(t *testing.T) {
	tel := &DefaultProxyTelemetry{}
	tel.open(10001)
	tel.open(10002)
	route := dashboardProxyRoute{defaultProxy: true}
	tel.add(10001, "member-a", 5, 0, route)
	tel.add(10001, "member-b", 0, 12, route)
	tel.add(10002, "member-b", 0, 24, route)
	var samples []defaultProxyApp
	if err := json.Unmarshal([]byte(tel.Drain()), &samples); err != nil {
		t.Fatal(err)
	}
	if len(samples) != 2 || samples[0].UID != 10002 || samples[0].Tag != "member-b" || samples[1].Tag != "" || samples[1].Up != 5 || samples[1].Down != 12 {
		t.Fatalf("unexpected sample: %+v", samples)
	}
	if err := json.Unmarshal([]byte(tel.Drain()), &samples); err != nil {
		t.Fatal(err)
	}
	if len(samples) != 2 || samples[0].Up+samples[0].Down+samples[1].Up+samples[1].Down != 0 {
		t.Fatalf("counters were not drained: %+v", samples)
	}
}

func TestDashboardPolicyTrafficIsCurrentSampleOnly(t *testing.T) {
	tel := &DefaultProxyTelemetry{}
	flow := &defaultProxyFlow{
		telemetry: tel,
		tag: "apppolicy-policy-a-proxy",
		route: dashboardProxyRoute{policyID: "policy-a"},
	}
	flow.add(0, 120)
	if flow.bind(10001) { t.Fatal("policy-only flow should not retain default-route presence") }
	var items []defaultProxyApp
	if err := json.Unmarshal([]byte(tel.Drain()), &items); err != nil || len(items) != 1 || items[0].PolicyID != "policy-a" || items[0].UID != 10001 {
		t.Fatalf("policy traffic missing: %+v, %v", items, err)
	}
	if got := tel.Drain(); got != "" { t.Fatalf("idle policy icon remained active: %s", got) }
}

func TestDashboardActiveConnectionSurvivesBufferingPause(t *testing.T) {
	tel := &DefaultProxyTelemetry{}
	flow := &defaultProxyFlow{telemetry: tel, tag: "proxy", route: dashboardProxyRoute{defaultProxy: true}}
	flow.add(8, 12)
	if got := tel.Drain(); got != "" { t.Fatalf("unverified flow published: %s", got) }
	if !flow.bind(10001) { t.Fatal("flow registration failed") }
	var items []defaultProxyApp
	if err := json.Unmarshal([]byte(tel.Drain()), &items); err != nil || len(items) != 1 || items[0].Up != 8 || items[0].Down != 12 {
		t.Fatalf("buffered counters missing: %+v, %v", items, err)
	}
	a := tel.apps[10001]
	a.last = time.Now().Add(-time.Minute)
	tel.apps[10001] = a
	if got := tel.Drain(); got == "" { t.Fatal("idle open connection lost") }
	tel.close(10001)
	a = tel.apps[10001]
	a.last = time.Now().Add(-time.Minute)
	tel.apps[10001] = a
	if got := tel.Drain(); got != "" { t.Fatalf("expired closed connection retained: %s", got) }
}
