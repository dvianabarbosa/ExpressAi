package com.expressai.application.port.in;

/** Three-state field update marker for partial-update commands.
 *
 * <p>Mirrors the JSON semantics of the MVP API where a request body may omit a field
 * (unchanged), include it with an empty value (clear), or set it to a value (set).
 *
 * @param <T> the field type
 */
public sealed interface Patch<T> permits Patch.Unchanged, Patch.Set, Patch.Clear {

  @SuppressWarnings("unchecked")
  static <T> Patch<T> unchanged() {
    return (Patch<T>) Unchanged.INSTANCE;
  }

  static <T> Patch<T> set(T value) {
    return new Set<>(value);
  }

  @SuppressWarnings("unchecked")
  static <T> Patch<T> clear() {
    return (Patch<T>) Clear.INSTANCE;
  }

  final class Unchanged<T> implements Patch<T> {
    static final Unchanged<?> INSTANCE = new Unchanged<>();
    private Unchanged() {}
  }

  record Set<T>(T value) implements Patch<T> {}

  final class Clear<T> implements Patch<T> {
    static final Clear<?> INSTANCE = new Clear<>();
    private Clear() {}
  }
}
