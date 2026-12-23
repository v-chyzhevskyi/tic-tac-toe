package com.tictactoe.session.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.tictactoe.session.adapters.out.memory.InMemorySessionRepository;
import com.tictactoe.session.domain.ErrorReason;
import com.tictactoe.session.domain.MutableClock;
import com.tictactoe.session.domain.Session;
import com.tictactoe.session.domain.SessionFixtures;
import com.tictactoe.session.domain.SessionNotFoundException;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ExpireSessionsTest {

  private static final Duration FINISHED_TTL = Duration.ofMinutes(20);
  private static final Duration NEVER_STARTED_TTL = Duration.ofMinutes(15);

  private final MutableClock clock = MutableClock.at("2026-01-01T00:00:00Z");
  private final InMemorySessionRepository repository = new InMemorySessionRepository();
  private final SessionFeed feed = new SessionFeed();
  private final ExpireSessions expire =
      new ExpireSessions(repository, feed, clock, FINISHED_TTL, NEVER_STARTED_TTL);

  private Session create() {
    return repository.create(
        Session.create(
            UUID.randomUUID(),
            SessionFixtures.RANDOM,
            null,
            SessionFixtures.RANDOM,
            null,
            clock.instant()),
        100,
        5);
  }

  @Test
  void aNeverStartedSessionIsRemoved15MinutesAfterCreationAndFreesItsSlot() {
    Session session = create();

    clock.advance(NEVER_STARTED_TTL.minusSeconds(1));
    expire.execute();
    assertThat(repository.findById(session.id())).isPresent();

    clock.advance(Duration.ofSeconds(1));
    assertThat(expire.execute()).isEqualTo(1);
    assertThat(repository.findById(session.id())).isEmpty();
    assertThat(repository.activeCount()).isZero();
  }

  @Test
  void aSessionStartedAtTheBoundaryIsKept() {
    Session session = create();
    clock.advance(NEVER_STARTED_TTL);
    repository.update(session.id(), s -> s.start(clock.instant()));

    expire.execute();

    assertThat(repository.findById(session.id())).isPresent();
    assertThat(repository.activeCount()).isEqualTo(1);
  }

  @Test
  void aRunningSessionIsNeverSwept() {
    Session session = create();
    repository.update(session.id(), s -> s.start(clock.instant()));

    clock.advance(Duration.ofHours(5));
    expire.execute();

    assertThat(repository.findById(session.id())).isPresent();
  }

  @Test
  void anEndedSessionIsRemoved20MinutesAfterItEnded() {
    Session session = create();
    repository.update(session.id(), s -> s.start(clock.instant()));
    clock.advance(Duration.ofMinutes(1));
    repository.update(session.id(), s -> s.error(ErrorReason.engineUnavailable(), clock.instant()));

    clock.advance(FINISHED_TTL.minusSeconds(1));
    expire.execute();
    assertThat(repository.findById(session.id())).isPresent();

    clock.advance(Duration.ofSeconds(1));
    expire.execute();
    assertThat(repository.findById(session.id())).isEmpty();
    assertThat(repository.activeCount()).isZero();
  }

  @Test
  void followersOfARemovedSessionAreCompleted() {
    Session session = create();
    SessionFeedTest.Recorder recorder = new SessionFeedTest.Recorder();
    feed.subscribe(
        session.id(), 0, () -> repository.findById(session.id()).orElseThrow(), recorder);

    clock.advance(NEVER_STARTED_TTL);
    expire.execute();

    assertThat(recorder.isCompleted()).isTrue();
  }

  @Test
  void aRemovedSessionIsAnsweredExactlyLikeAnUnknownOne() {
    Session session = create();
    clock.advance(NEVER_STARTED_TTL);
    expire.execute();
    GetSession get = new GetSession(repository);
    StartSimulation start = new StartSimulation(repository, id -> {}, clock);
    UUID unknown = UUID.randomUUID();

    Throwable unknownRead = catchThrowable(() -> get.execute(unknown));
    // The stream opens through the same read, so it fails the same way.
    for (Throwable removed :
        new Throwable[] {
          catchThrowable(() -> get.execute(session.id())),
          catchThrowable(() -> start.execute(session.id()))
        }) {
      assertThat(removed)
          .isInstanceOf(SessionNotFoundException.class)
          .hasMessage(unknownRead.getMessage());
    }
    assertThat(unknownRead).isInstanceOf(SessionNotFoundException.class);
  }
}
