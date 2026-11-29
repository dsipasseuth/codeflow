package com.codeflow.result;

import static com.codeflow.result.Result.ok;
import static java.util.Collections.unmodifiableList;
import static java.util.Objects.requireNonNull;

import com.codeflow.result.Result.Err;
import com.codeflow.result.Result.Ok;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/** Operations applicable to general collections, without imposing list or set result semantics. */
public final class ResultCollectionUtils {

  private ResultCollectionUtils() {}

  /** Sorts any collection into an unmodifiable list using the supplied comparator. */
  public static <T> Function<Collection<? extends T>, List<T>> sorted(
      Comparator<? super T> comparator) {
    requireNonNull(comparator);
    return collection -> {
      List<T> sorted = new ArrayList<>(collection.size());
      sorted.addAll(collection);
      sorted.sort(comparator);
      return unmodifiableList(sorted);
    };
  }

  /** Performs an action on every element of a collection. */
  public static <T> Consumer<Collection<? extends T>> forEach(Consumer<? super T> consumer) {
    requireNonNull(consumer);
    return collection -> collection.forEach(consumer);
  }

  /**
   * Returns an {@link Result.Ok} containing all success values in encounter order, or
   * short-circuits on the first {@link Result.Err} and returns its cause.
   */
  public static <T> Result<List<T>> collectValuesOrFail(Collection<Result<T>> results) {
    List<T> values = new ArrayList<>(results.size());
    for (Result<T> result : results) {
      switch (result) { // throws on null, intentional
        case Ok<T>(var value) -> values.add(value);
        case Err<T> err -> {
          return err.into();
        }
      }
    }
    return ok(unmodifiableList(values));
  }

  /** Collects all success values, ignoring failures, in encounter order. */
  public static <T> List<T> collectOnlyValues(Collection<Result<T>> results) {
    List<T> values = new ArrayList<>(results.size());
    for (Result<T> result : results) {
      switch (result) { // throws on null, intentional
        case Ok<T>(var value) -> values.add(value);
        case Err<T> ignored -> {}
      }
    }
    return unmodifiableList(values);
  }

  /** Collects all failure causes, ignoring successes, in encounter order. */
  public static <T> List<Cause> collectOnlyCauses(Collection<Result<T>> results) {
    List<Cause> causes = new ArrayList<>();
    for (Result<T> result : results) {
      switch (result) { // throws on null, intentional
        case Ok<T> ignored -> {}
        case Err<T>(var cause) -> causes.add(cause);
      }
    }
    return unmodifiableList(causes);
  }
}
