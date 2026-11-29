package com.codeflow.result;

import static com.codeflow.result.Result.err;
import static com.codeflow.result.Result.ok;
import static com.codeflow.result.ResultListUtils.chunk;
import static com.codeflow.result.ResultListUtils.chunkIf;
import static com.codeflow.result.ResultListUtils.filter;
import static com.codeflow.result.ResultListUtils.map;
import static com.codeflow.result.ResultListUtils.multiMap;
import static com.codeflow.result.ResultStreamUtils.collect;
import static java.util.stream.Collectors.toList;
import static java.util.stream.IntStream.range;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("ResultListUtils Fluent Pipeline Suite")
class ResultListUtilsTest {

  private static Cause fakeCause() {
    return new FakeCause("list error");
  }

  @Test
  @DisplayName("Fluent pipeline: map preserves order and duplicates")
  void testMap() {
    Result<List<Integer>> result = ok(List.of("a", "bb", "a")).then(map(String::length));
    assertEquals(ok(List.of(1, 2, 1)), result);
  }

  @Test
  @DisplayName("Fluent pipeline: multiMap emits zero or more values per element")
  void testMultiMap() {
    Result<List<String>> result =
        ok(List.of("a", "b"))
            .then(
                multiMap(
                    (String value, Consumer<String> out) -> {
                      out.accept(value);
                      out.accept(value.toUpperCase());
                    }));
    assertEquals(ok(List.of("a", "A", "b", "B")), result);
  }

  @Test
  @DisplayName("Fluent pipeline: filter preserves order and duplicates")
  void testFilter() {
    Result<List<String>> result = ok(List.of("a", "bb", "a")).then(filter(s -> s.length() == 1));
    assertEquals(ok(List.of("a", "a")), result);
  }

  @Test
  @DisplayName("Fluent pipeline: fixed-size chunks are lazy sub-list views")
  void fixedChunks() {
    List<Integer> source = List.of(1, 2, 3, 4, 5);
    Result<Stream<List<Integer>>> chunks = ok(source).then(chunk(2));
    Result<List<List<Integer>>> result = chunks.then(collect(toList()));
    assertEquals(ok(List.of(List.of(1, 2), List.of(3, 4), List.of(5))), result);
    result.ifOk(
        values ->
            values.forEach(
                chunk -> assertThrows(UnsupportedOperationException.class, () -> chunk.add(99))));
  }

  @Test
  @DisplayName("Default chunk size is 1,000")
  void defaultChunkSize() {
    List<Integer> source = range(0, 1_001).boxed().toList();
    Result<List<Integer>> sizes =
        ok(source).then(chunk()).then(chunks -> chunks.map(List::size).toList());
    assertEquals(ok(List.of(1_000, 1)), sizes);
  }

  @Test
  @DisplayName("Fluent pipeline: chunkIf groups adjacent matching elements")
  void predicateChunks() {
    Result<List<List<Integer>>> result =
        ok(List.of(1, 1, 2, 2, 2, 3, 1)).then(chunkIf(Integer::equals)).then(collect(toList()));
    assertEquals(ok(List.of(List.of(1, 1), List.of(2, 2, 2), List.of(3), List.of(1))), result);
  }

  @Test
  @DisplayName("Err bypasses list transformations")
  void errPropagation() {
    AtomicBoolean invoked = new AtomicBoolean();
    Result<List<Integer>> result =
        Result.<List<String>>err(fakeCause())
            .then(
                map(
                    value -> {
                      invoked.set(true);
                      return value.length();
                    }));
    assertEquals(err(fakeCause()), result);
    assertFalse(invoked.get());
  }

  @Test
  @DisplayName("List chunking validates size and arguments")
  void argumentAndSizeGuards() {
    assertThrows(IllegalArgumentException.class, () -> chunk(0));
    assertThrows(IllegalArgumentException.class, () -> chunk(-1));
    assertThrows(NullPointerException.class, () -> ok(List.of("a")).then(chunkIf(null)));
    assertThrows(NullPointerException.class, () -> ok(List.of("a")).then(map(null)));
    assertThrows(NullPointerException.class, () -> ok(List.of("a")).then(multiMap(null)));
    assertThrows(NullPointerException.class, () -> ok(List.of("a")).then(filter(null)));
  }
}
