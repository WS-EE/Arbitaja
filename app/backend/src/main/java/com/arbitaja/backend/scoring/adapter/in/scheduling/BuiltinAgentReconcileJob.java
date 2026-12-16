package com.arbitaja.backend.scoring.adapter.in.scheduling;

import com.arbitaja.backend.scoring.core.port.in.builtin.MaintainBuiltinAgentUseCase;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Keeps the Server Built-in Agent in step (spec 0042): once the backend has started, then every 5 minutes.
 * Does nothing while {@code BUILTIN_AGENT_ENABLED} is off.
 */
@Component
@RequiredArgsConstructor
@Log4j2
public class BuiltinAgentReconcileJob {

    private final MaintainBuiltinAgentUseCase maintainBuiltinAgent;

    @EventListener(ApplicationReadyEvent.class)
    public void atStartup() {
        run();
    }

    @Scheduled(fixedDelayString = "${app.builtin-agent.reconcile-interval:PT5M}",
        initialDelayString = "${app.builtin-agent.reconcile-interval:PT5M}")
    public void run() {
        try {
            maintainBuiltinAgent.reconcile();
        } catch (RuntimeException e) {
            log.error("Built-in agent: reconcile failed; it is tried again on the next run", e);
        }
    }
}
