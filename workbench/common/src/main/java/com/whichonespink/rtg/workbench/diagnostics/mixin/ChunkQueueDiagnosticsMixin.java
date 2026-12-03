package com.whichonespink.rtg.workbench.diagnostics.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import net.minecraft.server.level.ChunkTaskDispatcher;

import com.whichonespink.rtg.workbench.diagnostics.ProfilingEvents;

/**
 * Measures chunk-dispatcher queue wait separately from the submitted runnable's execution.
 *
 * <p>Tasks are wrapped only while queue profiling is enabled. The wrapper runs the original
 * runnable and finishes its timing event even if that runnable throws. It doesn't change
 * the dispatcher's ordering or consume the task's exception.</p>
 */
@Mixin(ChunkTaskDispatcher.class)
public abstract class ChunkQueueDiagnosticsMixin {

    @ModifyVariable(method = "submit", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private Runnable rtg$measureQueue(Runnable original, Runnable submitted, long chunk) {

        if (!ProfilingEvents.queueEnabled()) {
            return original;
        }

        return new TimedTask(original, chunk, System.identityHashCode(this));
    }

    public static final class TimedTask implements Runnable {

        private final Runnable original;
        private final ProfilingEvents.QueueWait wait = new ProfilingEvents.QueueWait();

        public TimedTask(Runnable original, long chunk, int dispatcher) {

            this.original = original;
            wait.chunk = chunk;
            wait.dispatcher = dispatcher;
            wait.submittedThread = Thread.currentThread().getName();
            wait.begin();
        }

        @Override
        public void run() {

            wait.end();
            if (wait.shouldCommit()) {
                wait.commit();
            }

            ProfilingEvents.TaskRun run = new ProfilingEvents.TaskRun();
            run.chunk = wait.chunk;
            run.dispatcher = wait.dispatcher;
            run.begin();
            try {
                original.run();
            }
            finally {
                run.end();
                if (run.shouldCommit()) {
                    run.commit();
                }
            }
        }
    }
}
