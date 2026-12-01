package com.codeflow.result;

import static java.util.Collections.unmodifiableList;
import static java.util.Objects.requireNonNull;
import static java.util.Spliterators.spliteratorUnknownSize;
import static java.util.stream.IntStream.range;
import static java.util.stream.StreamSupport.stream;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.ListIterator;
import java.util.NoSuchElementException;
import java.util.Spliterator;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;

/** List-preserving transformations and lazy chunking using {@link List#subList(int, int)} views. */
public final class ResultListUtils {

  private static final int DEFAULT_CHUNK_SIZE = 1_000;

  private ResultListUtils() {}

  /** Maps list elements, preserving encounter order and duplicates. */
  public static <T, R> Function<List<? extends T>, List<R>> map(
      Function<? super T, ? extends R> fn) {
    requireNonNull(fn);
    return list -> list.stream().<R>map(fn).toList();
  }

  /** Expands each list element to zero or more values, preserving encounter order. */
  public static <T, R> Function<List<? extends T>, List<R>> multiMap(
      BiConsumer<? super T, ? super Consumer<R>> fn) {
    requireNonNull(fn);
    return list -> list.stream().mapMulti(fn).toList();
  }

  /** Filters a list, preserving encounter order and duplicates. */
  public static <T> Function<List<? extends T>, List<T>> filter(Predicate<? super T> predicate) {
    requireNonNull(predicate);
    return list -> {
      List<T> filtered = new ArrayList<>();
      for (T value : list) {
        if (predicate.test(value)) {
          filtered.add(value);
        }
      }
      return unmodifiableList(filtered);
    };
  }

  /**
   * Creates a function partitioning a list into lazy sub-list views up to {@code
   * DEFAULT_CHUNK_SIZE} elements.
   */
  public static <T> Function<List<T>, Stream<List<T>>> chunk() {
    return chunk(DEFAULT_CHUNK_SIZE);
  }

  /**
   * Creates a function partitioning a list into lazy sub-list views up to {@code size} elements.
   */
  public static <T> Function<List<T>, Stream<List<T>>> chunk(int size) {
    if (size <= 0) {
      throw new IllegalArgumentException("Chunk size must be positive");
    }
    return list -> {
      var listSize = list.size();
      var chunkCount = (int) ((listSize + (long) size - 1) / size);
      return range(0, chunkCount)
          .mapToObj(
              i -> {
                int start = i * size;
                int end = start + Math.min(size, listSize - start);
                return list.subList(start, end);
              });
    };
  }

  /**
   * Groups adjacent elements into runs. The predicate receives {@code (previous, current)}; {@code
   * true} keeps the current element in the run, while {@code false} starts a new run. Each emitted
   * chunk is a sub-list view of the original list.
   */
  public static <T> Function<List<T>, Stream<List<T>>> chunkIf(
      BiPredicate<? super T, ? super T> predicate) {
    requireNonNull(predicate);
    return list -> {
      Iterator<List<T>> chunks = new PredicateChunkIterator<>(list, predicate);
      return stream(
          spliteratorUnknownSize(chunks, Spliterator.ORDERED | Spliterator.NONNULL), false);
    };
  }

  private static final class PredicateChunkIterator<T> implements Iterator<List<T>> {
    private final List<T> list;
    private final ListIterator<T> iterator;
    private final BiPredicate<? super T, ? super T> predicate;
    private int start;

    private PredicateChunkIterator(List<T> list, BiPredicate<? super T, ? super T> predicate) {
      this.list = list;
      this.iterator = list.listIterator();
      this.predicate = predicate;
    }

    @Override
    public boolean hasNext() {
      return iterator.hasNext();
    }

    @Override
    public List<T> next() {
      if (!hasNext()) {
        throw new NoSuchElementException();
      }
      T previous = iterator.next();
      int end = iterator.nextIndex();
      while (iterator.hasNext()) {
        T current = iterator.next();
        if (!predicate.test(previous, current)) {
          iterator.previous();
          break;
        }
        previous = current;
        end++;
      }
      List<T> chunk = list.subList(start, end);
      start = end;
      return chunk;
    }
  }
}
