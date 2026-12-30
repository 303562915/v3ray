package router

import (
	"context"

	"github.com/xtls/xray-core/app/observatory"
	"github.com/xtls/xray-core/common"
	"github.com/xtls/xray-core/core"
	"github.com/xtls/xray-core/features/extension"
)

// PriorityStrategy picks the first candidate that the observatory reports as alive.
// Candidate order comes from the balancer selector; the app writes zero-padded rank tags so
// the order survives Xray's lexicographic tag selection. A dead candidate is skipped and the
// next candidate is tried. An empty result lets the balancer use its static fallbackTag.
type PriorityStrategy struct {
	ctx         context.Context
	observatory extension.Observatory
}

func (s *PriorityStrategy) GetPrincipleTarget(candidates []string) []string {
	return []string{s.PickOutbound(candidates)}
}

func (s *PriorityStrategy) InjectContext(ctx context.Context) {
	s.ctx = ctx
	common.Must(core.RequireFeatures(s.ctx, func(o extension.Observatory) error {
		s.observatory = o
		return nil
	}))
}

func (s *PriorityStrategy) PickOutbound(candidates []string) string {
	if s.observatory == nil {
		return ""
	}
	report, err := s.observatory.GetObservation(s.ctx)
	if err != nil {
		return ""
	}
	result, ok := report.(*observatory.ObservationResult)
	if !ok {
		return ""
	}
	alive := make(map[string]bool, len(result.Status))
	for _, status := range result.Status {
		if status.Alive {
			alive[status.OutboundTag] = true
		}
	}
	for _, tag := range candidates {
		if alive[tag] {
			return tag
		}
	}
	return ""
}
