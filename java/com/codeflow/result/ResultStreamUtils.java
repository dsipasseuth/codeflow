package com.codeflow.result;

import static com.codeflow.result.Result.ok;
import static java.util.Collections.unmodifiableList;
import static java.util.Objects.requireNonNull;
import static java.util.Spliterators.spliteratorUnknownSize;
import static java.util.stream.Collectors.toUnmodifiableList;
import static java.util.stream.StreamSupport.stream;

import com.codeflow.result.Result.Err;
import com.codeflow.result.Result.Ok;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Spliterator;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collector;
import java.util.stream.Stream;

/**
 * Utility transformations and resource-safe terminal operations for {@link Stream}, optimized for
 * use with {@link Result}.
 */
public final class ResultStreamUtils {

  private static final int DEFAULT_CHUNK_SIZE = 1_000;

  private ResultStreamUtils() {}

  public static <T, R> Function<Stream<T>, Stream<R>> map(Function<? super T, ? extends R> fn) {
    requireNonNull(fn);
    return stream -> stream.map(fn);
  }

  /**
   * Lifts multi-mapping logic into a stream transformation, explicitly preserving input/output
   * typing.
   */
  public static <T, R> Function<Stream<T>, Stream<R>> mapMulti(
      BiConsumer<? super T, ? super Consumer<R>> out) {
    requireNonNull(out);
    return stream -> stream.mapMulti(out);
  }

  /** Filters a stream. */
  public static <T> Function<Stream<T>, Stream<T>> filter(Predicate<? super T> predicate) {
    requireNonNull(predicate);
    return stream -> stream.filter(predicate);
  }

  /**
   * Splits a stream into chunks of at most DEFAULT_CHUNK_SIZE elements, collecting each chunk into
   * a list.
   */
  public static <T> Function<Stream<T>, Stream<List<T>>> chunk() {
    return chunk(DEFAULT_CHUNK_SIZE);
  }

  /** Splits a stream into fixed-size chunks, collecting each chunk into a list. */
  public static <T> Function<Stream<T>, Stream<List<T>>> chunk(int size) {
    return chunk(size, toUnmodifiableList());
  }

  /**
   * Splits a stream into chunks of at most DEFAULT_CHUNK_SIZE elements using the supplied
   * collector.
   */
  public static <T, A, R> Function<Stream<T>, Stream<R>> chunk(
      Collector<? super T, A, R> collector) {
    return chunk(DEFAULT_CHUNK_SIZE, collector);
  }

  /** Splits a stream into fixed-size chunks using the supplied collector for each chunk. */
  public static <T, A, R> Function<Stream<T>, Stream<R>> chunk(
      int size, Collector<? super T, A, R> collector) {
    if (size <= 0) {
      throw new IllegalArgumentException("size must be positive");
    }
    requireNonNull(collector);
    return stream -> chunked(stream, size, (_, _) -> true, collector);
  }

  /** Groups adjacent stream elements into runs, collecting each run into a list. */
  public static <T> Function<Stream<T>, Stream<List<T>>> chunkIf(
      BiPredicate<? super T, ? super T> predicate) {
    return chunkIf(predicate, toUnmodifiableList());
  }

  /**
   * Groups adjacent elements into runs using the supplied collector. The predicate receives {@code
   * (previous, current)}; {@code true} keeps the current element in the run, while {@code false}
   * starts a new run.
   */
  public static <T, A, R> Function<Stream<T>, Stream<R>> chunkIf(
      BiPredicate<? super T, ? super T> predicate, Collector<? super T, A, R> collector) {
    requireNonNull(predicate);
    requireNonNull(collector);
    return stream -> chunked(stream, 0, predicate, collector);
  }

  /** Consumes each element of a stream and closes the stream when done. */
  public static <T> Consumer<Stream<T>> forEach(Consumer<? super T> consumer) {
    requireNonNull(consumer);
    return stream -> {
      try (stream) {
        stream.forEach(consumer);
      }
    };
  }

  /** Collects a stream with the given collector and closes the stream when done. */
  public static <T, A, R> Function<Stream<T>, R> collect(Collector<? super T, A, R> collector) {
    requireNonNull(collector);
    return stream -> {
      try (stream) {
        return stream.collect(collector);
      }
    };
  }

  /** Returns all success values, or short-circuits on the first failure and returns its cause. */
  public static <T> Result<List<T>> collectValuesOrFail(Stream<Result<T>> stream) {
    try (stream) {
      List<T> values = new ArrayList<>();
      Iterator<Result<T>> iterator = stream.iterator();
      while (iterator.hasNext()) {
        Result<T> item = iterator.next();
        switch (item) {
          case Err<T> err -> {
            return err.into();
          }
          case Ok<T>(var value) -> values.add(value);
        }
      }
      return ok(unmodifiableList(values));
    }
  }

  /** Collects all success values, ignoring failures, in encounter order. */
  public static <T> List<T> collectOnlyValues(Stream<Result<T>> stream) {
    try (stream) {
      return stream.<T>mapMulti(Result::ifOk).toList();
    }
  }

  /** Collects all failure causes, ignoring successes, in encounter order. */
  public static <T> List<Cause> collectOnlyCauses(Stream<Result<T>> stream) {
    try (stream) {
      return stream.<Cause>mapMulti(Result::ifErr).toList();
    }
  }

  private static <T, A, R> Stream<R> chunked(
      Stream<T> source,
      int maxChunkSize,
      BiPredicate<? super T, ? super T> predicate,
      Collector<? super T, A, R> collector) {
    Iterator<T> input = source.iterator();
    Iterator<R> chunks = new StreamChunkIterator<>(input, collector, maxChunkSize, predicate);
    return stream(spliteratorUnknownSize(chunks, Spliterator.ORDERED | Spliterator.NONNULL), false)
        .onClose(source::close);
  }

  private static final class StreamChunkIterator<T, A, R> implements Iterator<R> {
    private final Iterator<T> input;
    private final Supplier<A> supplier;
    private final BiConsumer<A, ? super T> accumulator;
    private final Function<A, R> finisher;
    private final int maxChunkSize;
    private final BiPredicate<? super T, ? super T> predicate;

    private T pending;
    private boolean hasPending;

    private StreamChunkIterator(
        Iterator<T> input,
        Collector<? super T, A, R> collector,
        int maxChunkSize,
        BiPredicate<? super T, ? super T> predicate) {
      this.input = input;
      this.supplier = collector.supplier();
      this.accumulator = collector.accumulator();
      this.finisher = collector.finisher();
      this.maxChunkSize = maxChunkSize;
      this.predicate = predicate;
    }

    @Override
    public boolean hasNext() {
      return hasPending || input.hasNext();
    }

    @Override
    public R next() {
      if (!hasNext()) {
        throw new NoSuchElementException();
      }

      A container = supplier.get();
      T previous = hasPending ? pending : input.next();
      pending = null;
      hasPending = false;

      accumulator.accept(container, previous);

      int count = 1;
      while ((maxChunkSize == 0 || count < maxChunkSize) && input.hasNext()) {
        T current = input.next();

        if (!predicate.test(previous, current)) {
          pending = current;
          hasPending = true;
          break;
        }

        accumulator.accept(container, current);
        previous = current;
        count++;
      }

      return finisher.apply(container);
    }
  }
}
