package com.codeflow.result;

import static com.codeflow.result.Result.err;
import static com.codeflow.result.Result.ok;
import static com.codeflow.result.ResultStreamUtils.chunk;
import static com.codeflow.result.ResultStreamUtils.chunkIf;
import static com.codeflow.result.ResultStreamUtils.collect;
import static com.codeflow.result.ResultStreamUtils.collectOnlyCauses;
import static com.codeflow.result.ResultStreamUtils.collectOnlyValues;
import static com.codeflow.result.ResultStreamUtils.filter;
import static com.codeflow.result.ResultStreamUtils.forEach;
import static com.codeflow.result.ResultStreamUtils.map;
import static com.codeflow.result.ResultStreamUtils.mapMulti;
import static java.util.stream.Collectors.joining;
import static java.util.stream.Collectors.toList;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.stream.Collector;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("ResultStreamUtils Pipeline Suite")
class ResultStreamUtilsTest {

  private static Cause fakeCause(String message) {
    return new FakeCause(message);
  }

  @Test
  @DisplayName("Fluent pipeline: map, filter, and collect")
  void mapFilterCollect() {
    Result<List<Integer>> result =
        ok(Stream.of("apple", "banana", "cherry"))
            .then(map(String::length))
            .then(filter(length -> length > 5))
            .then(collect(toList()));
    assertEquals(ok(List.of(6, 6)), result);
  }

  @Test
  @DisplayName("Fluent pipeline: multiMap expansion")
  void testMultiMap() {
    Result<List<String>> result =
        ok(Stream.of("a", "b"))
            .then(
                mapMulti(
                    (String value, Consumer<String> out) -> {
                      out.accept(value);
                      out.accept(value.toUpperCase());
                    }))
            .then(collect(toList()));
    assertEquals(ok(List.of("a", "A", "b", "B")), result);
  }

  @Test
  @DisplayName("Fluent pipeline: fixed-size chunks")
  void fixedChunks() {
    Result<List<List<Integer>>> result =
        ok(Stream.of(1, 2, 3, 4, 5)).then(chunk(2)).then(collect(toList()));
    assertEquals(ok(List.of(List.of(1, 2), List.of(3, 4), List.of(5))), result);
  }

  @Test
  @DisplayName("Default chunk size is 1,000")
  void defaultChunkSize() {
    Result<List<Integer>> sizes =
        ok(Stream.iterate(0, value -> value + 1).limit(1_001))
            .then(chunk())
            .then(chunks -> chunks.map(List::size).toList());
    assertEquals(ok(List.of(1_000, 1)), sizes);
  }

  @Test
  @DisplayName("Fluent pipeline: custom collector for fixed-size chunks")
  void customChunkCollector() {
    Result<List<String>> result =
        ok(Stream.of("a", "b", "c", "d")).then(chunk(2, joining("-"))).then(collect(toList()));
    assertEquals(ok(List.of("a-b", "c-d")), result);
  }

  @Test
  @DisplayName("Fluent pipeline: chunkIf groups adjacent elements")
  void predicateChunks() {
    Result<List<List<Integer>>> result =
        ok(Stream.of(1, 1, 2, 2, 2, 3, 1)).then(chunkIf(Integer::equals)).then(collect(toList()));
    assertEquals(ok(List.of(List.of(1, 1), List.of(2, 2, 2), List.of(3), List.of(1))), result);
  }

  @Test
  @DisplayName("Fluent pipeline: chunkIf supports custom collectors")
  void customPredicateChunkCollector() {
    Result<List<String>> result =
        ok(Stream.of("aa", "ab", "bc", "bd"))
            .then(chunkIf((left, right) -> left.charAt(0) == right.charAt(0), joining(",")))
            .then(collect(toList()));
    assertEquals(ok(List.of("aa,ab", "bc,bd")), result);
  }

  @Test
  @DisplayName("Chunk stream closes its source when terminal collector closes it")
  void chunkClosesSource() {
    AtomicBoolean closed = new AtomicBoolean();
    Stream<Integer> source = Stream.of(1, 2, 3).onClose(() -> closed.set(true));
    Result<List<List<Integer>>> result = ok(source).then(chunk(2)).then(collect(toList()));
    assertEquals(ok(List.of(List.of(1, 2), List.of(3))), result);
    assertTrue(closed.get());
  }

  @Test
  @DisplayName("Fluent pipeline: forEach consumes and closes stream")
  void testForEach() {
    List<Integer> visited = new ArrayList<>();
    AtomicBoolean closed = new AtomicBoolean();
    Stream<Integer> source = Stream.of(1, 2, 3).onClose(() -> closed.set(true));
    ok(source).ifOk(forEach(visited::add));
    assertEquals(List.of(1, 2, 3), visited);
    assertTrue(closed.get());
  }

  @Test
  @DisplayName("collectValuesOrFail short-circuits on the first Err and closes source")
  void testCollectValuesOrFail() {
    Cause cause = fakeCause("first failure");
    AtomicBoolean reachedAfterError = new AtomicBoolean();
    AtomicBoolean closed = new AtomicBoolean();
    Stream<Result<Integer>> source =
        Stream.<Result<Integer>>of(ok(1), err(cause), err(fakeCause("later")))
            .peek(
                item -> {
                  if (item.equals(err(fakeCause("later")))) reachedAfterError.set(true);
                })
            .onClose(() -> closed.set(true));
    assertEquals(err(cause), ResultStreamUtils.collectValuesOrFail(source));
    assertFalse(reachedAfterError.get());
    assertTrue(closed.get());
  }

  @Test
  @DisplayName("collectOnlyValues and collectOnlyCauses preserve encounter order")
  void collectOnly() {
    Cause first = fakeCause("first");
    Cause second = fakeCause("second");
    assertEquals(List.of(2, 4), collectOnlyValues(Stream.of(ok(2), err(first), ok(4))));
    assertEquals(
        List.of(first, second), collectOnlyCauses(Stream.of(err(first), ok(3), err(second))));
  }

  @Test
  @DisplayName("Err bypasses intermediate stream transformations")
  void errPropagation() {
    AtomicBoolean invoked = new AtomicBoolean();
    Result<List<String>> result =
        Result.<Stream<String>>err(fakeCause("failure"))
            .then(
                map(
                    value -> {
                      invoked.set(true);
                      return value;
                    }))
            .then(filter(_ -> true))
            .then(collect(toList()));
    assertEquals(err(fakeCause("failure")), result);
    assertFalse(invoked.get());
  }

  @Test
  @DisplayName("collectValuesOrFail closes source when iterator acquisition fails")
  void collectValuesOrFailClosesSourceWhenIteratorAcquisitionFails() {
    AtomicBoolean closed = new AtomicBoolean();

    Stream<Result<Integer>> source = Stream.of(ok(1)).onClose(() -> closed.set(true));

    assertEquals(1, source.count()); // consume the stream.

    assertThrows(IllegalStateException.class, () -> ResultStreamUtils.collectValuesOrFail(source));

    assertTrue(closed.get());
  }

  @Test
  @DisplayName("Stream chunking validates sizes and functional arguments")
  void argumentGuards() {
    assertThrows(IllegalArgumentException.class, () -> chunk(0));
    assertThrows(IllegalArgumentException.class, () -> chunk(-1));
    assertThrows(
        NullPointerException.class, () -> chunk((Collector<Integer, ?, List<Integer>>) null));
    assertThrows(NullPointerException.class, () -> chunkIf(null));
    assertThrows(NullPointerException.class, () -> ok(Stream.of(1)).then(map(null)));
    assertThrows(NullPointerException.class, () -> ok(Stream.of(1)).then(mapMulti(null)));
    assertThrows(NullPointerException.class, () -> ok(Stream.of(1)).then(filter(null)));
    assertThrows(NullPointerException.class, () -> ok(Stream.of(1)).then(collect(null)));
  }
}
