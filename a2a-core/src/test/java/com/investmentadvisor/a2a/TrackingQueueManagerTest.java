package com.investmentadvisor.a2a;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.a2aproject.sdk.server.events.EventQueue;
import org.a2aproject.sdk.server.events.QueueManager;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("REQ-CON-7")
class TrackingQueueManagerTest {

    private final QueueManager delegate = mock(QueueManager.class);
    private final A2aRuntime.TrackingQueueManager tracking = new A2aRuntime.TrackingQueueManager(delegate);
    private final EventQueue queue = mock(EventQueue.class);

    @Test
    void closesExactlyTheQueuesTheCurrentCallCreatedAndCountsOnlyOpenOnes() {
        when(delegate.createOrTap("t1")).thenReturn(queue);
        when(delegate.get("t1")).thenReturn(queue);

        assertThat(tracking.createOrTap("t1")).isSameAs(queue);
        tracking.add("t2", queue);
        assertThat(tracking.openCount()).isEqualTo(1); // t2 has no queue in the delegate

        tracking.closeRecorded();
        verify(delegate).close("t1");
        verify(delegate).close("t2");

        when(delegate.get("t1")).thenReturn(null);
        assertThat(tracking.openCount()).isZero();
        tracking.closeRecorded(); // nothing recorded any more: no further closes
    }

    @Test
    void everythingElseIsDelegated() throws Exception {
        var builder = mock(EventQueue.EventQueueBuilder.class);
        when(delegate.get("t")).thenReturn(queue);
        when(delegate.tap("t")).thenReturn(queue);
        when(delegate.getActiveChildQueueCount("t")).thenReturn(3);
        when(delegate.getEventQueueBuilder("t")).thenReturn(builder);
        when(delegate.createBaseEventQueueBuilder("t")).thenReturn(builder);

        assertThat(tracking.get("t")).isSameAs(queue);
        assertThat(tracking.tap("t")).isSameAs(queue);
        assertThat(tracking.getActiveChildQueueCount("t")).isEqualTo(3);
        assertThat(tracking.getEventQueueBuilder("t")).isSameAs(builder);
        assertThat(tracking.createBaseEventQueueBuilder("t")).isSameAs(builder);
        tracking.close("t");
        tracking.awaitQueuePollerStart(queue);
        verify(delegate).close("t");
        verify(delegate).awaitQueuePollerStart(queue);
    }
}
