package ch.usi.studysystem.domain.common;

/**
 * Named counters for new ids, like a SQL {@code SEQUENCE} / {@code IDENTITY}. Implemented on MongoDB by
 * {@code dal/mongo/MongoSequenceGenerator} (a {@code counters} collection with an atomic {@code $inc}).
 */
public interface SequenceGenerator {

    /** The next value of the counter, starting at 1. Safe under concurrent calls. */
    long next(String counter);

    /** Moves the counter up to at least {@code value} (never down), e.g. to skip ids that already exist. */
    void raiseTo(String counter, long value);
}
