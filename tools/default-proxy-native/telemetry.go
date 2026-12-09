package dispatcher

import (
	"context"
	"encoding/json"
	"sort"
	"sync"
	"strings"
	"time"

	"github.com/xtls/xray-core/common"
	"github.com/xtls/xray-core/common/buf"
	"github.com/xtls/xray-core/common/net"
	"github.com/xtls/xray-core/common/session"
	"github.com/xtls/xray-core/features/outbound"
	"github.com/xtls/xray-core/transport"
)

// This observer belongs to one dispatcher (one running core), never to the whole process.
// Only serializable counters cross the Android bridge; no socket addresses leave the dispatcher.
type DefaultProxyTelemetry struct {
	mu sync.Mutex
	apps map[int]defaultProxyApp
	lookups chan struct{}
	events []dashboardEvent
}

type defaultProxyApp struct {
	UID int `json:"uid"`
	Up int64 `json:"up"`
	Down int64 `json:"down"`
	Tag string `json:"tag,omitempty"`
	last time.Time
	mixed bool
	connections int
	Connected bool `json:"connected"`
}

// One switch/probe step, drained to the app and written to the session log with a timestamp.
type dashboardEvent struct {
	Kind string `json:"kind"`           // "probe"
	Tag string `json:"tag"`             // outbound tag (the group member)
	Alive bool `json:"alive"`           // probe outcome
	Delay int64 `json:"delay"`          // probe delay in ms; 0 when dead
	Reason string `json:"reason,omitempty"` // why the probe died
	At int64 `json:"at"`                // unix millis
}

// The observatory lives in another package and has no reference to the dispatcher, so the two
// cross-package hooks (probe results) reach the telemetry through this process-wide slot. One core
// per daemon process, so a singleton is the right shape.
var dashboardTelemetryInstance *DefaultProxyTelemetry
var dashboardTelemetryMu sync.RWMutex

// DashboardTelemetryNoteProbe records one observatory probe outcome. It is called from the patched
// observatory for every member on every probe round.
func DashboardTelemetryNoteProbe(outbound string, alive bool, delay int64, reason string) {
	dashboardTelemetryMu.RLock()
	t := dashboardTelemetryInstance
	dashboardTelemetryMu.RUnlock()
	if t != nil {
		t.noteProbe(outbound, alive, delay, reason)
	}
}

func (d *DefaultDispatcher) EnableDefaultProxyTelemetry() *DefaultProxyTelemetry {
	t := &DefaultProxyTelemetry{lookups: make(chan struct{}, 8)}
	d.defaultProxyTelemetry = t
	dashboardTelemetryMu.Lock()
	dashboardTelemetryInstance = t
	dashboardTelemetryMu.Unlock()
	return t
}

func (t *DefaultProxyTelemetry) noteProbe(outbound string, alive bool, delay int64, reason string) {
	t.mu.Lock()
	defer t.mu.Unlock()
	t.events = append(t.events, dashboardEvent{
		Kind: "probe", Tag: outbound, Alive: alive, Delay: delay, Reason: reason, At: time.Now().UnixMilli(),
	})
	if len(t.events) > 256 {
		t.events = t.events[len(t.events)-256:]
	}
}

// DrainEvents returns the accumulated probe steps since the last read and clears them. The daemon
// reads it once per second and writes each step to the session log with its own timestamp.
func (t *DefaultProxyTelemetry) DrainEvents() string {
	t.mu.Lock()
	if len(t.events) == 0 {
		t.mu.Unlock()
		return ""
	}
	snapshot := t.events
	t.events = nil
	t.mu.Unlock()
	payload, _ := json.Marshal(snapshot)
	return string(payload)
}

func (t *DefaultProxyTelemetry) add(uid int, tag string, up, down int64) {
	if up == 0 && down == 0 { return }
	t.mu.Lock()
	defer t.mu.Unlock()
	a, ok := t.apps[uid]
	if !ok { return }
	a.UID = uid
	if a.Up+a.Down == 0 { a.Tag = tag } else if a.Tag != tag { a.mixed = true }
	a.Up += up
	a.Down += down
	a.last = time.Now()
	t.apps[uid] = a
}

// Drain resets rates but retains recently active UIDs briefly, so icons don't flicker between bursts.
func (t *DefaultProxyTelemetry) Drain() string {
	now := time.Now()
	t.mu.Lock()
	var snapshot []defaultProxyApp
	for uid, entry := range t.apps {
		if entry.connections == 0 && now.Sub(entry.last) > 45*time.Second {
			delete(t.apps, uid)
			continue
		}
		if entry.mixed { entry.Tag = "" }
		entry.Connected = entry.connections > 0
		snapshot = append(snapshot, entry)
		entry.Up, entry.Down, entry.Tag, entry.mixed = 0, 0, "", false
		t.apps[uid] = entry
	}
	t.mu.Unlock()
	if len(snapshot) == 0 { return "" }
	sort.Slice(snapshot, func(i, j int) bool {
		a, b := snapshot[i], snapshot[j]
		if a.Up+a.Down != b.Up+b.Down { return a.Up+a.Down > b.Up+b.Down }
		if !a.last.Equal(b.last) { return a.last.After(b.last) }
		return a.UID < b.UID
	})
	// Keep all bounded entries for correct aggregate and outlet agreement. The UI only draws its slots.
	payload, _ := json.Marshal(snapshot)
	return string(payload)
}

const defaultProxyDashboardRule = "v3ray.dashboard.default-proxy"

func isDefaultProxyRoute(pick int, rule, tag string) bool {
	if pick == 1 { return false }
	if pick == 0 { return tag == "proxy" }
	return pick == 2 && (rule == defaultProxyDashboardRule || strings.HasPrefix(rule, "v3ray.dashboard.default-app-")) && tag != "" && tag != "direct" && tag != "block"
}

func isProxyHandler(handler outbound.Handler) bool {
	h, ok := handler.(interface{ DashboardProxyOutbound() bool })
	return ok && h.DashboardProxyOutbound()
}

func (t *DefaultProxyTelemetry) observe(ctx context.Context, ob *session.Outbound, link *transport.Link, pick int, rule, tag string) {
	if !isDefaultProxyRoute(pick, rule, tag) { return }
	in := session.InboundFromContext(ctx)
	if in == nil || in.Name != "tun" { return }
	src, dst := in.Source, ob.OriginalTarget
	if !src.IsValid() || !dst.IsValid() || src.Port == 0 || dst.Port == 0 ||
		!src.Address.Family().IsIP() || !dst.Address.Family().IsIP() { return }
	var network string
	switch dst.Network {
	case net.Network_TCP: network = "tcp"
	case net.Network_UDP: network = "udp"
	default: return
	}
	// Resolve asynchronously: don't delay any packet on Android's Binder service. A short retry
	// handles sockets not yet visible to the first lookup. Keep pre-lookup byte totals on the
	// connection (not payloads), and publish them only after its owner is verified.
	select {
	case t.lookups <- struct{}{}:
	default:
		return
	}
	flow := &defaultProxyFlow{telemetry: t, tag: tag}
	link.Reader = &defaultProxyReader{Reader: link.Reader, flow: flow}
	link.Writer = &defaultProxyWriter{Writer: link.Writer, flow: flow}
	go func() {
		defer func() { <-t.lookups }()
		started := time.Now()
		for i := 0; i < 3; i++ {
			if ctx.Err() != nil || time.Since(started) > time.Second { return }
			uid, _, _, err := net.FindProcess(network, src.Address.IP().String(), uint16(src.Port), dst.Address.IP().String(), uint16(dst.Port))
			if err == nil && uid >= 10000 && ctx.Err() == nil && time.Since(started) <= time.Second {
				if flow.bind(uid) { context.AfterFunc(ctx, func() { t.close(uid) }) }
				return
			}
			if i < 2 {
				select {
				case <-ctx.Done(): return
				case <-time.After(80 * time.Millisecond):
				}
			}
		}
	}()
}

func (t *DefaultProxyTelemetry) open(uid int) bool {
	t.mu.Lock()
	defer t.mu.Unlock()
	if t.apps == nil { t.apps = make(map[int]defaultProxyApp) }
	a, exists := t.apps[uid]
	if !exists && len(t.apps) >= 32 {
		var oldest defaultProxyApp
		for _, entry := range t.apps {
			if entry.connections == 0 && (oldest.last.IsZero() || entry.last.Before(oldest.last)) { oldest = entry }
		}
		if oldest.last.IsZero() { return false }
		delete(t.apps, oldest.UID)
	}
	a.UID, a.last = uid, time.Now()
	a.connections++
	t.apps[uid] = a
	return true
}

func (t *DefaultProxyTelemetry) close(uid int) {
	t.mu.Lock()
	defer t.mu.Unlock()
	a, exists := t.apps[uid]
	if !exists || a.connections == 0 { return }
	a.last = time.Now()
	a.connections--
	t.apps[uid] = a
}

type defaultProxyFlow struct {
	mu sync.Mutex
	telemetry *DefaultProxyTelemetry
	tag string
	uid int
	up, down int64
}

func (f *defaultProxyFlow) bind(uid int) bool {
	f.mu.Lock()
	defer f.mu.Unlock()
	if !f.telemetry.open(uid) { return false }
	f.uid = uid
	f.telemetry.add(uid, f.tag, f.up, f.down)
	f.up, f.down = 0, 0
	return true
}

func (f *defaultProxyFlow) add(up, down int64) {
	if up == 0 && down == 0 { return }
	f.mu.Lock()
	defer f.mu.Unlock()
	if f.uid == 0 {
		f.up += up
		f.down += down
	} else {
		f.telemetry.add(f.uid, f.tag, up, down)
	}
}

type defaultProxyReader struct {
	buf.Reader
	flow *defaultProxyFlow
}

func (r *defaultProxyReader) ReadMultiBuffer() (buf.MultiBuffer, error) {
	mb, err := r.Reader.ReadMultiBuffer()
	r.flow.add(int64(mb.Len()), 0)
	return mb, err
}

func (r *defaultProxyReader) ReadMultiBufferTimeout(timeout time.Duration) (buf.MultiBuffer, error) {
	reader, ok := r.Reader.(buf.TimeoutReader)
	if !ok { return nil, buf.ErrReadTimeout }
	mb, err := reader.ReadMultiBufferTimeout(timeout)
	r.flow.add(int64(mb.Len()), 0)
	return mb, err
}

func (r *defaultProxyReader) Interrupt() { _ = common.Interrupt(r.Reader) }

type defaultProxyWriter struct {
	buf.Writer
	flow *defaultProxyFlow
}

func (w *defaultProxyWriter) WriteMultiBuffer(mb buf.MultiBuffer) error {
	size := int64(mb.Len())
	err := w.Writer.WriteMultiBuffer(mb)
	if err == nil { w.flow.add(0, size) }
	return err
}

func (w *defaultProxyWriter) Close() error { return common.Close(w.Writer) }
func (w *defaultProxyWriter) Interrupt() { _ = common.Interrupt(w.Writer) }
