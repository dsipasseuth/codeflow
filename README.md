# Codeflow

**Railway-Oriented Programming for synchronous Java.**

Codeflow is a lightweight Java library for composing operations that may fail using a fluent `Result<T>` API.

It is inspired by [Railway-Oriented Programming](https://fsharpforfunandprofit.com/rop/).

## Requirements

- Java 21+

## Design

Codeflow is best used at contract boundaries, where one layer communicates with another — for example, Controller ↔ Service, Service ↔ Repository, or Domain Service ↔ Domain Service.

Within a layer, prefer plain Java unless `Result<T>` provides a clear benefit. Not every method needs to return a `Result`.

`Result<T>` makes the possibility of failure visible in method signatures. Failures are represented by a `Cause`, allowing applications to define their own failure types. Document expected failure causes separately: the single generic parameter does not encode an exhaustive list of possible causes.

Codeflow is designed for synchronous programming. It should generally not be used alongside asynchronous or reactive libraries such as Reactor or RxJava, which already provide their own mechanisms for composing operations and handling failures.

Its composition model uses concepts such as short-circuiting, failure propagation and recovery, also found in asynchronous and reactive programming. Familiarity with these patterns may make a later transition to those paradigms easier to understand.

## Getting started

### 1. Represent success and failure

Operations return a `Result<T>`:

```java
import static com.codeflow.result.Result.ok;

Result<String> greeting = ok("hello");

Result<Integer> length = greeting.then(String::length);
```

### 2. Expose failures at contract boundaries

Consider a repository responsible for retrieving user documents. Its contract returns a `Result`, making potential failures visible to its callers.

```java
import com.codeflow.result.Cause;

public interface UserDocumentRepository {

    /**
     * @return ok(document) or err(AccessDenied)
     */
    Result<UserDocument> findById(String documentId);

    sealed interface RepositoryFailure extends Cause
        permits AccessDenied {}

    record AccessDenied(String documentId)
        implements RepositoryFailure {}
}
```

`AccessDenied` is one documented failure. Other causes can be introduced as the repository's contract evolves.

### 3. Compose operations

A service can build on the repository contract without manually checking every result.

Use `then` to transform a successful value:

```java
private DocumentView toDocumentView(UserDocument document) {
    ...
}

Result<DocumentView> view = repository.findById(documentId)
    .then(this::toDocumentView);
```

Use `thenApply` when the next operation itself returns a `Result`:

```java
private Result<DocumentContent> loadDocumentContent(UserDocument document) {
    ...
}

Result<DocumentContent> content = repository.findById(documentId)
    .thenApply(this::loadDocumentContent);
```

If an operation fails, subsequent transformations are skipped and the failure propagates.

### 4. Handle failures

Failures are values, not just exceptions. This allows applications to inspect them independently of Java's exception hierarchy.

Define application-specific failure types using records:

```java
record UserNotFound(String userId) implements Cause {}

record SettingsNotFound(String userId) implements Cause {}
```

Java 21 pattern matching can then be used to inspect the failure:

```java
switch (cause) {
    case UserNotFound(var userId) -> ...
    case SettingsNotFound(var userId) -> ...
}
```

You can also recover from failures. For example, load default settings if loading user settings fails:

```java
Result<Settings> settings = loadUserSettings(userId)
    .recover(cause -> loadDefaultSettings());
```

This example recovers from any failure returned by `loadUserSettings`.

### 5. Integrate exception-throwing operations

Not every existing API returns a `Result`. When an operation may throw, use `trying` or `thenTrying` to explicitly capture exceptions.

```java
import static com.codeflow.result.Result.trying;

Result<User> user = trying(() -> repository.findUser(userId));

Result<Order> order = user.thenTrying(this::createOrder);
```

This makes the conversion from exceptions to failure values explicit.

## Combining results

When an operation depends on multiple independent results, use `Combiner`:

```java
import static com.codeflow.result.combiner.Combiner.begin;

Result<OrderSummary> summary = begin(loadUser(userId))
    .andThenApply(() -> loadCart(userId))
    .andThen(this::calculateTotal)
    .then((user, cart, total) ->
        new OrderSummary(user.id(), cart.size(), total)
    );
```

## Collections and streams

Codeflow also provides utilities for working with collections and streams of results.

| Utility | Purpose |
|---|---|
| `ResultCollectionUtils` | General collection operations |
| `ResultListUtils` | List transformations and chunking |
| `ResultSetUtils` | Set transformations |
| `ResultStreamUtils` | Stream transformations and collectors |

For example, transform and filter a list while keeping the operation inside the `Result` pipeline:

```java
import static com.codeflow.result.ResultListUtils.filter;
import static com.codeflow.result.ResultListUtils.map;

Result<List<String>> names = loadUsers()
    .then(map(User::name))
    .then(filter(name -> !name.isBlank()));
```

Failed results bypass these transformations and propagate unchanged.

## Further reading

- [Railway-Oriented Programming](https://fsharpforfunandprofit.com/rop/)
- [Against Railway-Oriented Programming](https://fsharpforfunandprofit.com/posts/against-railway-oriented-programming/)

## License

[Apache License 2.0](LICENSE)