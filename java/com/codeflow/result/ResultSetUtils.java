package com.codeflow.result;

import static java.util.Collections.unmodifiableList;
import static java.util.Collections.unmodifiableSet;
import static java.util.Objects.requireNonNull;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/** Set-input transformations with explicit output collection semantics. */
public final class ResultSetUtils {

  private ResultSetUtils() {}

  /** Maps set elements into a set; duplicate mapped values are collapsed. */
  public static <T, R> Function<Set<? extends T>, Set<R>> mapToSet(
      Function<? super T, ? extends R> mapper) {
    requireNonNull(mapper);
    return set -> {
      Set<R> mapped = new LinkedHashSet<>();
      for (T value : set) {
        mapped.add(mapper.apply(value));
      }
      return unmodifiableSet(mapped);
    };
  }

  /** Maps set elements into a list, preserving source iteration order and mapped duplicates. */
  public static <T, R> Function<Set<? extends T>, List<R>> mapToList(
      Function<? super T, ? extends R> mapper) {
    requireNonNull(mapper);
    return set -> {
      List<R> mapped = new ArrayList<>(set.size());
      for (T value : set) {
        mapped.add(mapper.apply(value));
      }
      return unmodifiableList(mapped);
    };
  }

  /** Expands set elements into a set; duplicate emitted values are collapsed. */
  public static <T, R> Function<Set<? extends T>, Set<R>> multiMapToSet(
      BiConsumer<? super T, ? super Consumer<R>> mapper) {
    requireNonNull(mapper);
    return set -> {
      Set<R> mapped = new LinkedHashSet<>();
      Consumer<R> sink = mapped::add;
      for (T value : set) {
        mapper.accept(value, sink);
      }
      return unmodifiableSet(mapped);
    };
  }

  /** Expands set elements into a list, preserving source iteration and emission order. */
  public static <T, R> Function<Set<? extends T>, List<R>> multiMapToList(
      BiConsumer<? super T, ? super Consumer<R>> mapper) {
    requireNonNull(mapper);
    return set -> {
      List<R> mapped = new ArrayList<>();
      Consumer<R> sink = mapped::add;
      for (T value : set) {
        mapper.accept(value, sink);
      }
      return unmodifiableList(mapped);
    };
  }

  /** Filters a set, retaining set uniqueness semantics. */
  public static <T> Function<Set<? extends T>, Set<T>> filter(Predicate<? super T> predicate) {
    requireNonNull(predicate);
    return set -> {
      Set<T> filtered = new LinkedHashSet<>();
      for (T value : set) {
        if (predicate.test(value)) {
          filtered.add(value);
        }
      }
      return unmodifiableSet(filtered);
    };
  }
}
