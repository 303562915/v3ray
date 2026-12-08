package dispatcher

import (
	"context"
	"encoding/json"
	"sort"
	"sync"
	"sync/atomic"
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
}

type defaultProxyApp struct {
	UID int `json:"uid"`
	Up int64 `json:"up"`
	Down int64 `json:"down"`
	Tag string `json:"tag,omitempty"`
	last time.Time
	mixed bool
}

func (d *DefaultDispatcher) EnableDefaultProxyTelemetry() *DefaultProxyTelemetry {
	t := &DefaultProxyTelemetry{lookups: make(chan struct{}, 8)}
	d.defaultProxyTelemetry = t
	return t
}

func (t *DefaultProxyTelemetry) add(uid int, tag string, up, down int64) {
	if up == 0 && down == 0 { return }
	t.mu.Lock()
	defer t.mu.Unlock()
	if t.apps == nil { t.apps = make(map[int]defaultProxyApp) }
	a, ok := t.apps[uid]
	if !ok && len(t.apps) >= 32 {
		var oldest defaultProxyApp
		for _, entry := range t.apps {
			if oldest.last.IsZero() || entry.last.Before(oldest.last) { oldest = entry }
		}
		delete(t.apps, oldest.UID)
	}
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
		if now.Sub(entry.last) > 6*time.Second {
			delete(t.apps, uid)
			continue
		}
		if entry.mixed { entry.Tag = "" }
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
	return pick == 2 && rule == defaultProxyDashboardRule && tag != "" && tag != "direct" && tag != "block"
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
	// Never make forwarding wait for the platform Binder lookup. Under pressure skip telemetry,
	// and do not attribute any payload transferred before the UID is confirmed.
	select {
	case t.lookups <- struct{}{}:
	default:
		return
	}
	owner := new(atomic.Int32)
	started := time.Now()
	go func() {
		defer func() { <-t.lookups }()
		if ctx.Err() != nil || time.Since(started) > time.Second { return }
		uid, _, _, err := net.FindProcess(network, src.Address.IP().String(), uint16(src.Port), dst.Address.IP().String(), uint16(dst.Port))
		if err == nil && uid >= 10000 && ctx.Err() == nil && time.Since(started) <= time.Second {
			owner.Store(int32(uid))
		}
	}()
	link.Reader = &defaultProxyReader{Reader: link.Reader, t: t, owner: owner, tag: tag}
	link.Writer = &defaultProxyWriter{Writer: link.Writer, t: t, owner: owner, tag: tag}
}

type defaultProxyReader struct {
	buf.Reader
	t *DefaultProxyTelemetry
	owner *atomic.Int32
	tag string
}

func (r *defaultProxyReader) ReadMultiBuffer() (buf.MultiBuffer, error) {
	mb, err := r.Reader.ReadMultiBuffer()
	if uid := r.owner.Load(); uid > 0 { r.t.add(int(uid), r.tag, int64(mb.Len()), 0) }
	return mb, err
}

func (r *defaultProxyReader) ReadMultiBufferTimeout(timeout time.Duration) (buf.MultiBuffer, error) {
	reader, ok := r.Reader.(buf.TimeoutReader)
	if !ok { return nil, buf.ErrReadTimeout }
	mb, err := reader.ReadMultiBufferTimeout(timeout)
	if uid := r.owner.Load(); uid > 0 { r.t.add(int(uid), r.tag, int64(mb.Len()), 0) }
	return mb, err
}

func (r *defaultProxyReader) Interrupt() { _ = common.Interrupt(r.Reader) }

type defaultProxyWriter struct {
	buf.Writer
	t *DefaultProxyTelemetry
	owner *atomic.Int32
	tag string
}

func (w *defaultProxyWriter) WriteMultiBuffer(mb buf.MultiBuffer) error {
	size := int64(mb.Len())
	err := w.Writer.WriteMultiBuffer(mb)
	if uid := w.owner.Load(); err == nil && uid > 0 { w.t.add(int(uid), w.tag, 0, size) }
	return err
}

func (w *defaultProxyWriter) Close() error { return common.Close(w.Writer) }
func (w *defaultProxyWriter) Interrupt() { _ = common.Interrupt(w.Writer) }
