package com.tictactoe.session.adapters.out.memory;

import static com.tictactoe.session.domain.SessionFixtures.MODEL;
import static com.tictactoe.session.domain.SessionFixtures.MODEL_A;
import static com.tictactoe.session.domain.SessionFixtures.RANDOM;
import static com.tictactoe.session.domain.SessionFixtures.T0;
import static com.tictactoe.session.domain.SessionFixtures.created;
import static com.tictactoe.session.domain.SessionFixtures.createdWithModels;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tictactoe.session.domain.ErrorReason;
import com.tictactoe.session.domain.ModelSessionLimitReachedException;
import com.tictactoe.session.domain.Session;
import com.tictactoe.session.domain.SessionLimitReachedException;
import com.tictactoe.session.domain.SessionNotFoundException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

class InMemorySessionRepositoryTest {

  private final InMemorySessionRepository repository = new InMemorySessionRepository();

  @Test
  void createStoresTheSessionAndReservesASlot() {
    Session session = created();

    repository.create(session, 2, 5);

    assertThat(repository.findById(session.id())).containsSame(session);
    assertThat(repository.activeCount()).isEqualTo(1);
  }

  @Test
  void createBeyondTheLimitStoresNothing() {
    repository.create(created(), 1, 5);
    Session refused = created();

    assertThatThrownBy(() -> repository.create(refused, 1, 5))
        .isInstanceOf(SessionLimitReachedException.class)
        .hasMessage("Too many games are running. Try again shortly.");
    assertThat(repository.findById(refused.id())).isEmpty();
    assertThat(repository.activeCount()).isEqualTo(1);
  }

  @Test
  void simultaneousCreatesNeverExceedTheLimit() throws Exception {
    int limit = 10;
    CountDownLatch go = new CountDownLatch(1);
    List<Future<Boolean>> results = new ArrayList<>();
    try (ExecutorService pool = Executors.newFixedThreadPool(16)) {
      for (int i = 0; i < 50; i++) {
        results.add(
            pool.submit(() -> {
              go.await();
              try {
                repository.create(created(), limit, 5);
                return true;
              } catch (SessionLimitReachedException e) {
                return false;
              }
            }));
      }
      go.countDown();
      int accepted = 0;
      for (Future<Boolean> f : results) {
        accepted += f.get() ? 1 : 0;
      }
      assertThat(accepted).isEqualTo(limit);
    }
    assertThat(repository.activeCount()).isEqualTo(limit);
  }

  @Test
  void endingASessionReleasesItsSlotExactlyOnce() {
    Session session = created();
    repository.create(session, 1, 5);
    repository.update(session.id(), s -> s.start(T0));

    repository.update(session.id(), s -> s.error(ErrorReason.engineUnavailable(), T0));
    assertThat(repository.activeCount()).isZero();

    repository.update(session.id(), s -> s); // a later no-op update of an ended session
    assertThat(repository.activeCount()).isZero();
    repository.create(created(), 1, 5); // the slot is free again
  }

  @Test
  void updateOfAnUnknownIdThrowsAndInsertsNothing() {
    UUID unknown = UUID.randomUUID();

    assertThatThrownBy(() -> repository.update(unknown, s -> s))
        .isInstanceOf(SessionNotFoundException.class);
    assertThat(repository.findById(unknown)).isEmpty();
  }

  @Test
  void anExceptionInsideTheUpdateLeavesTheSessionUnchanged() {
    Session session = created();
    repository.create(session, 1, 5);

    assertThatThrownBy(() ->
            repository.update(
                session.id(),
                s -> {
                  throw new IllegalStateException("boom");
                }))
        .isInstanceOf(IllegalStateException.class);
    assertThat(repository.findById(session.id())).containsSame(session);
  }

  private static Session modelSession() {
    return createdWithModels(MODEL, MODEL_A, RANDOM, null);
  }

  @Test
  void aModelSessionReservesARunningAndAModelSlot() {
    repository.create(modelSession(), 100, 5);
    repository.create(created(), 100, 5);

    assertThat(repository.activeCount()).isEqualTo(2);
    assertThat(repository.modelCount()).isEqualTo(1);
  }

  @Test
  void theSixthModelSessionIsRefusedAndStoresNothing() {
    for (int i = 0; i < 5; i++) {
      repository.create(modelSession(), 100, 5);
    }
    Session refused = modelSession();

    assertThatThrownBy(() -> repository.create(refused, 100, 5))
        .isInstanceOf(ModelSessionLimitReachedException.class)
        .hasMessage("Too many games with a language model are running. Try again shortly.");
    assertThat(repository.findById(refused.id())).isEmpty();
    assertThat(repository.activeCount()).isEqualTo(5);
    assertThat(repository.modelCount()).isEqualTo(5);
  }

  @Test
  void aFullModelLimitDoesNotAffectASessionWithoutAModelPlayer() {
    for (int i = 0; i < 5; i++) {
      repository.create(modelSession(), 100, 5);
    }

    repository.create(created(), 100, 5);

    assertThat(repository.activeCount()).isEqualTo(6);
    assertThat(repository.modelCount()).isEqualTo(5);
  }

  @Test
  void whenBothLimitsAreFullTheRunningLimitRefusalWins() {
    repository.create(modelSession(), 2, 1);
    repository.create(created(), 2, 1);

    assertThatThrownBy(() -> repository.create(modelSession(), 2, 1))
        .isInstanceOf(SessionLimitReachedException.class);
    assertThat(repository.modelCount()).isEqualTo(1);
  }

  @Test
  void aModelLimitOfOneRefusesTheSecondModelSession() {
    repository.create(modelSession(), 100, 1);

    assertThatThrownBy(() -> repository.create(modelSession(), 100, 1))
        .isInstanceOf(ModelSessionLimitReachedException.class);
  }

  @Test
  void anEndedModelSessionReleasesBothSlotsExactlyOnce() {
    Session finished = modelSession();
    Session errored = modelSession();
    repository.create(finished, 100, 2);
    repository.create(errored, 100, 2);
    repository.update(errored.id(), s -> s.start(T0));

    repository.update(errored.id(), s -> s.error(ErrorReason.providerKeyRefused(), T0));
    repository.update(errored.id(), s -> s);

    assertThat(repository.activeCount()).isEqualTo(1);
    assertThat(repository.modelCount()).isEqualTo(1);
    repository.create(modelSession(), 100, 2); // the model slot is free again
  }

  @Test
  void aNeverStartedModelSessionRemovedByRetentionReleasesBothSlots() {
    Session session = modelSession();
    repository.create(session, 100, 5);

    repository.removeIf(s -> s.id().equals(session.id()));

    assertThat(repository.activeCount()).isZero();
    assertThat(repository.modelCount()).isZero();
  }

  @Test
  void simultaneousModelCreatesNeverExceedTheModelLimit() throws Exception {
    CountDownLatch go = new CountDownLatch(1);
    List<Future<Boolean>> results = new ArrayList<>();
    try (ExecutorService pool = Executors.newFixedThreadPool(20)) {
      for (int i = 0; i < 20; i++) {
        results.add(
            pool.submit(() -> {
              go.await();
              try {
                repository.create(modelSession(), 100, 5);
                return true;
              } catch (ModelSessionLimitReachedException e) {
                return false;
              }
            }));
      }
      go.countDown();
      int accepted = 0;
      for (Future<Boolean> f : results) {
        accepted += f.get() ? 1 : 0;
      }
      assertThat(accepted).isEqualTo(5);
    }
    assertThat(repository.activeCount()).isEqualTo(5);
    assertThat(repository.modelCount()).isEqualTo(5);
  }
}
