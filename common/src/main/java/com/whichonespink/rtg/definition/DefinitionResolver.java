package com.whichonespink.rtg.definition;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

import com.google.gson.JsonObject;

import com.whichonespink.rtg.api.definition.DefinitionContributor;
import com.whichonespink.rtg.api.definition.DefinitionEdit;
import com.whichonespink.rtg.api.definition.DefinitionKey;
import com.whichonespink.rtg.api.definition.DefinitionSink;
import com.whichonespink.rtg.api.definition.DefinitionValidator;

/**
 * Resolves an ordered sequence of definition transactions against a validated baseline.
 *
 * <p>Each transaction edits a private copy and runs every validator before becoming the current snapshot.
 * Rejected transactions leave the accepted definitions intact and add a warning. Callers must supply origins
 * in ascending tier, priority and source order.
 *
 * <p>Contributors run in sorted ID order with a sink that's valid only on the calling thread during the
 * callback. A failed callback discards all its pending submissions. Freezing ends the session and returns the
 * accepted snapshot, transaction history and warnings.
 */
public final class DefinitionResolver {

    /**
     * Internal schema adapters canonicalize copied documents before validation and subsequent edits.
     */
    public interface Normalizer extends DefinitionValidator {

        void normalize(Map<DefinitionKey, JsonObject> documents);

        default void prepare(Map<DefinitionKey, JsonObject> documents, DefinitionEdit edit) {

        }
    }

    public enum Tier {MOD, PACK, CONFIG}

    public record Origin(Tier tier, int priority, String source) implements Comparable<Origin> {

        public Origin {

            Objects.requireNonNull(tier);
            if (source == null || source.isBlank() || priority < 0) {
                throw new IllegalArgumentException("A layer needs a source and nonnegative priority");
            }
        }

        @Override
        public int compareTo(Origin other) {

            int order = tier.compareTo(other.tier);
            if (order == 0) {
                order = Integer.compare(priority, other.priority);
            }

            return order == 0 ? source.compareTo(other.source) : order;
        }
    }

    public record Accepted(Origin origin, String transaction, List<DefinitionEdit> edits) {

        public Accepted {

            edits = List.copyOf(edits);
        }
    }

    public record Result(DefinitionSnapshot definitions, List<Accepted> accepted, List<String> warnings) {

        public Result {

            accepted = List.copyOf(accepted);
            warnings = List.copyOf(warnings);
        }
    }

    private record Pending(String id, List<DefinitionEdit> edits) {

    }

    private final List<DefinitionValidator> validators;
    private final List<Accepted> accepted = new ArrayList<>();
    private final List<String> warnings = new ArrayList<>();
    private final Set<String> transactions = new HashSet<>();
    private DefinitionSnapshot current;
    private Origin last;
    private boolean frozen;

    public DefinitionResolver(Map<DefinitionKey, JsonObject> baseline, List<DefinitionValidator> validators) {

        this.validators = List.copyOf(validators);
        var documents = new DefinitionSnapshot(baseline).copyDocuments();
        normalize(documents);
        current = new DefinitionSnapshot(documents);
        validate(current);
    }

    public void contributors(Map<String, DefinitionContributor> providers) {

        checkMutable();
        for (var entry : new TreeMap<>(providers).entrySet()) {
            DefinitionKey.requireId(entry.getKey());
            var origin = new Origin(Tier.MOD, 0, entry.getKey());
            advance(origin);
            var sink = new ContributionScope();
            try {
                entry.getValue().contribute(sink);
            }
            catch (RuntimeException exception) {
                warnings.add(origin.source() + ": contributor discarded: " + exception.getMessage());
                continue;
            }
            finally {
                sink.active = false;
            }

            for (var pending : sink.pending) {
                apply(origin, pending.id(), pending.edits());
            }
        }
    }

    private static final class ContributionScope implements DefinitionSink {

        private final Thread owner = Thread.currentThread();
        private final List<Pending> pending = new ArrayList<>();
        private boolean active = true;

        @Override
        public void submit(String transactionId, List<DefinitionEdit> edits) {

            if (!active || Thread.currentThread() != owner) {
                throw new IllegalStateException("Definition contribution scope has ended or belongs to another thread");
            }

            if (pending.size() >= 1024) {
                throw new IllegalArgumentException("Too many definition transactions");
            }

            pending.add(new Pending(transactionId, List.copyOf(edits)));
        }
    }

    public boolean apply(Origin origin, String transaction, List<DefinitionEdit> edits) {

        checkMutable();
        advance(origin);
        try {
            DefinitionKey.requireId(transaction);
            String token = origin + "/" + transaction;
            if (!transactions.add(token)) {
                throw new IllegalArgumentException("Duplicate transaction id " + transaction);
            }

            if (edits.isEmpty() || edits.size() > 1024) {
                throw new IllegalArgumentException("Expected 1 to 1024 edits");
            }

            var candidate = current.copyDocuments();
            for (int index = 0; index < edits.size(); index++) {
                var edit = edits.get(index);
                try {
                    for (var validator : validators) {
                        if (validator instanceof Normalizer normalizer) {
                            normalizer.prepare(candidate, edit);
                        }
                    }

                    DefinitionPatches.apply(candidate, edit);
                    normalize(candidate);
                }
                catch (IllegalArgumentException exception) {
                    throw new IllegalArgumentException("edit " + index + " " + edit.definition() + edit.path()
                        + ": " + exception.getMessage(), exception);
                }
            }

            var snapshot = new DefinitionSnapshot(candidate);
            validate(snapshot);
            current = snapshot;
            accepted.add(new Accepted(origin, transaction, edits));
            return true;
        }
        catch (IllegalArgumentException exception) {
            warnings.add(origin.source() + " [" + transaction + "]: skipped transaction: " + exception.getMessage());
            return false;
        }
    }

    public Result freeze() {

        checkMutable();
        frozen = true;
        return new Result(current, accepted, warnings);
    }

    private void normalize(Map<DefinitionKey, JsonObject> documents) {

        for (var validator : validators) {
            if (validator instanceof Normalizer normalizer) {
                normalizer.normalize(documents);
            }
        }
    }

    private void validate(DefinitionSnapshot candidate) {

        for (var validator : validators) {
            validator.validate(candidate);
        }
    }

    private void advance(Origin origin) {

        if (last != null && origin.compareTo(last) < 0) {
            throw new IllegalStateException("Definition layers must be supplied in ascending priority order");
        }

        last = origin;
    }

    private void checkMutable() {

        if (frozen) {
            throw new IllegalStateException("Definition session is frozen");
        }
    }
}
