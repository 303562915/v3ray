package router

import (
	"context"
	"testing"

	"github.com/xtls/xray-core/app/observatory"
	"github.com/xtls/xray-core/features/extension"
	"google.golang.org/protobuf/proto"
)

type priorityTestObservatory struct {
	result *observatory.ObservationResult
}

func (o *priorityTestObservatory) Type() interface{} { return extension.ObservatoryType() }
func (o *priorityTestObservatory) Start() error     { return nil }
func (o *priorityTestObservatory) Close() error     { return nil }
func (o *priorityTestObservatory) GetObservation(context.Context) (proto.Message, error) {
	return o.result, nil
}

func TestPriorityPicksFirstAliveCandidate(t *testing.T) {
	status := func(tag string, alive bool) *observatory.OutboundStatus {
		return &observatory.OutboundStatus{OutboundTag: tag, Alive: alive}
	}
	strategy := &PriorityStrategy{
		observatory: &priorityTestObservatory{
			result: &observatory.ObservationResult{
				Status: []*observatory.OutboundStatus{
					status("first", false),
					status("second", true),
					status("third", true),
				},
			},
		},
	}

	if got := strategy.PickOutbound([]string{"first", "second", "third"}); got != "second" {
		t.Fatalf("PickOutbound() = %q, want second", got)
	}
}

func TestPrioritySkipsDeadFavoriteAndFallsBackToNext(t *testing.T) {
	status := func(tag string, alive bool) *observatory.OutboundStatus {
		return &observatory.OutboundStatus{OutboundTag: tag, Alive: alive}
	}
	strategy := &PriorityStrategy{
		observatory: &priorityTestObservatory{
			result: &observatory.ObservationResult{
				Status: []*observatory.OutboundStatus{
					status("favorite", false),
					status("next", true),
				},
			},
		},
	}

	if got := strategy.PickOutbound([]string{"favorite", "next"}); got != "next" {
		t.Fatalf("PickOutbound() = %q, want next", got)
	}
}

func TestPriorityReturnsEmptyWhenNoCandidateIsAlive(t *testing.T) {
	strategy := &PriorityStrategy{
		observatory: &priorityTestObservatory{
			result: &observatory.ObservationResult{
				Status: []*observatory.OutboundStatus{
					{OutboundTag: "first", Alive: false},
					{OutboundTag: "second", Alive: false},
				},
			},
		},
	}

	if got := strategy.PickOutbound([]string{"first", "second"}); got != "" {
		t.Fatalf("PickOutbound() = %q, want empty", got)
	}
}
