package com.codeflow.result;

import static com.codeflow.result.Result.err;
import static com.codeflow.result.Result.ok;
import static com.codeflow.result.ResultSetUtils.filter;
import static com.codeflow.result.ResultSetUtils.mapToList;
import static com.codeflow.result.ResultSetUtils.mapToSet;
import static com.codeflow.result.ResultSetUtils.multiMapToList;
import static com.codeflow.result.ResultSetUtils.multiMapToSet;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("ResultSetUtils Fluent Pipeline Suite")
class ResultSetUtilsTest {

  private static Cause fakeCause() {
    return new FakeCause("set error");
  }

  @SafeVarargs
  private static <T> Set<T> orderedSet(T... values) {
    return new LinkedHashSet<>(List.of(values));
  }

  @Test
  @DisplayName("mapToSet collapses duplicate mapped values")
  void testMapToSet() {
    Result<Set<Integer>> result =
        ok(orderedSet("one", "two", "three")).then(mapToSet(String::length));
    assertEquals(ok(Set.of(3, 5)), result);
  }

  @Test
  @DisplayName("mapToList preserves source traversal order and duplicate mapped values")
  void testMapToList() {
    Result<List<Integer>> result = ok(orderedSet("a", "bb", "c")).then(mapToList(String::length));
    assertEquals(ok(List.of(1, 2, 1)), result);
  }

  @Test
  @DisplayName("multiMapToSet collapses duplicate emitted values")
  void testMultiMapToSet() {
    Result<Set<String>> result =
        ok(orderedSet("a", "b"))
            .then(
                multiMapToSet(
                    (String value, Consumer<String> out) -> {
                      out.accept(value);
                      out.accept("shared");
                    }));
    assertEquals(ok(Set.of("a", "b", "shared")), result);
  }

  @Test
  @DisplayName("multiMapToList preserves emitted values and duplicates")
  void testMultiMapToList() {
    Result<List<String>> result =
        ok(orderedSet("a", "b"))
            .then(
                multiMapToList(
                    (String value, Consumer<String> out) -> {
                      out.accept(value);
                      out.accept(value);
                    }));
    assertEquals(ok(List.of("a", "a", "b", "b")), result);
  }

  @Test
  @DisplayName("filter retains set semantics")
  void testFilter() {
    Result<Set<Integer>> result = ok(orderedSet(1, 2, 3, 4)).then(filter(value -> value % 2 == 0));
    assertEquals(ok(Set.of(2, 4)), result);
  }

  @Test
  @DisplayName("Err bypasses set transformations")
  void errPropagation() {
    AtomicBoolean invoked = new AtomicBoolean();
    Result<Set<Integer>> result =
        Result.<Set<String>>err(fakeCause())
            .then(
                mapToSet(
                    value -> {
                      invoked.set(true);
                      return value.length();
                    }));
    assertEquals(err(fakeCause()), result);
    assertFalse(invoked.get());
  }

  @Test
  @DisplayName("Set transformations reject null arguments")
  void nullGuards() {
    assertThrows(NullPointerException.class, () -> ok(orderedSet("a")).then(mapToSet(null)));
    assertThrows(NullPointerException.class, () -> ok(orderedSet("a")).then(mapToList(null)));
    assertThrows(NullPointerException.class, () -> ok(orderedSet("a")).then(multiMapToSet(null)));
    assertThrows(NullPointerException.class, () -> ok(orderedSet("a")).then(multiMapToList(null)));
    assertThrows(NullPointerException.class, () -> ok(orderedSet("a")).then(filter(null)));
  }
}
