package com.codeflow.result;

import static com.codeflow.result.Result.err;
import static com.codeflow.result.Result.ok;
import static com.codeflow.result.ResultCollectionUtils.forEach;
import static com.codeflow.result.ResultCollectionUtils.sorted;
import static java.util.Comparator.comparingInt;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("ResultCollectionUtils Pipeline Suite")
class ResultCollectionUtilsTest {

  private static Cause fakeCause(String message) {
    return new FakeCause(message);
  }

  @Test
  @DisplayName("Fluent pipeline: sort a collection into a list")
  void sortedCollection() {
    Collection<String> values = Set.of("banana", "kiwi", "apple");
    Result<List<String>> result = ok(values).then(sorted(comparingInt(String::length)));
    assertEquals(ok(List.of("kiwi", "apple", "banana")), result);
  }

  @Test
  @DisplayName("Fluent pipeline: collect success values or short-circuit on first failure")
  void testCollectValuesOrFail() {
    Result<List<Integer>> success =
        ok(List.of(ok(3), ok(1), ok(2))).thenApply(ResultCollectionUtils::collectValuesOrFail);
    assertEquals(ok(List.of(3, 1, 2)), success);

    Cause cause = fakeCause("first failure");
    Result<List<Integer>> failure =
        ok(List.<Result<Integer>>of(ok(1), err(cause), ok(3)))
            .thenApply(ResultCollectionUtils::collectValuesOrFail);
    assertEquals(err(cause), failure);
  }

  @Test
  @DisplayName("Fluent pipeline: collect only success values")
  void testCollectOnlyValues() {
    Result<List<Integer>> result =
        ok(List.<Result<Integer>>of(ok(3), err(fakeCause("ignored")), ok(1)))
            .then(ResultCollectionUtils::collectOnlyValues);
    assertEquals(ok(List.of(3, 1)), result);
  }

  @Test
  @DisplayName("Fluent pipeline: collect only failure causes")
  void testCollectOnlyCauses() {
    Cause first = fakeCause("first");
    Cause second = fakeCause("second");
    Result<List<Cause>> result =
        ok(List.<Result<Integer>>of(ok(3), err(first), err(second)))
            .then(ResultCollectionUtils::collectOnlyCauses);
    assertEquals(ok(List.of(first, second)), result);
  }

  @Test
  @DisplayName("Fluent pipeline: forEach works with different collection types")
  void forEachCollection() {
    List<Integer> visited = new ArrayList<>();

    ok(List.of(1, 2, 3)).ifOk(forEach(visited::add));
    ok(new LinkedHashSet<>(List.of(4, 5))).ifOk(forEach(visited::add));

    assertEquals(List.of(1, 2, 3, 4, 5), visited);
  }

  @Test
  @DisplayName("rejects a null inputs")
  void nullComparatorGuard() {
    assertThrows(NullPointerException.class, () -> sorted(null));
    assertThrows(NullPointerException.class, () -> forEach(null));
  }
}
