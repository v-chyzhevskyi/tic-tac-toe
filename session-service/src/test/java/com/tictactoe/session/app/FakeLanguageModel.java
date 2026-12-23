package com.tictactoe.session.app;

import com.tictactoe.session.domain.LanguageModelName;
import com.tictactoe.session.domain.MutableClock;
import java.time.Duration;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;

/**
 * A scripted {@link LanguageModel}: each call takes the next step, which may spend time on the
 * {@link MutableClock}, block until interrupted, or throw. Every call is recorded.
 */
final class FakeLanguageModel implements LanguageModel {

  record Call(LanguageModelName model, ModelPrompt prompt) {}

  @FunctionalInterface
  interface Step {
    ModelOutcome run() throws InterruptedException;
  }

  private final MutableClock clock;
  private final Queue<Step> script = new ConcurrentLinkedQueue<>();
  final List<Call> calls = new CopyOnWriteArrayList<>();
  final CountDownLatch blocked = new CountDownLatch(1);
  volatile boolean interrupted;

  FakeLanguageModel(MutableClock clock) {
    this.clock = clock;
  }

  /** Answers {@code text} after spending {@code took} on the clock. */
  FakeLanguageModel answers(String text, Duration took) {
    script.add(() -> {
      clock.advance(took);
      return new ModelOutcome.Answer(text);
    });
    return this;
  }

  FakeLanguageModel answers(String text) {
    return answers(text, Duration.ofMillis(300));
  }

  FakeLanguageModel then(ModelOutcome outcome) {
    script.add(() -> {
      clock.advance(Duration.ofMillis(100));
      return outcome;
    });
    return this;
  }

  /** Blocks until the call is cancelled (interrupted), then records that. */
  FakeLanguageModel blocks() {
    script.add(() -> {
      blocked.countDown();
      try {
        Thread.sleep(Duration.ofMinutes(1));
      } catch (InterruptedException e) {
        interrupted = true;
        throw e;
      }
      return new ModelOutcome.Answer("{\"cell\": 1}");
    });
    return this;
  }

  FakeLanguageModel throwsUnexpectedly() {
    script.add(() -> {
      throw new IllegalStateException("a bug in our own adapter");
    });
    return this;
  }

  @Override
  public ModelOutcome ask(LanguageModelName model, ModelPrompt prompt) {
    calls.add(new Call(model, prompt));
    Step step = script.poll();
    if (step == null) {
      throw new AssertionError("no scripted step for call " + calls.size());
    }
    try {
      return step.run();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return new ModelOutcome.Temporary(ModelOutcome.Cause.TIMED_OUT);
    }
  }
}
