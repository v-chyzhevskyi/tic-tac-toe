package com.tictactoe.session.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tictactoe.session.adapters.out.memory.InMemorySessionRepository;
import com.tictactoe.session.domain.MutableClock;
import com.tictactoe.session.domain.Session;
import com.tictactoe.session.domain.SessionLimitReachedException;
import com.tictactoe.session.domain.SessionNotFoundException;
import com.tictactoe.session.domain.SimulationState;
import com.tictactoe.session.domain.StrategyName;
import com.tictactoe.session.domain.UnknownStrategyException;
import com.tictactoe.session.domain.strategy.StrategyCatalog;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CreateSessionTest {

  private final MutableClock clock = MutableClock.at("2026-01-01T00:00:00Z");
  private final InMemorySessionRepository repository = new InMemorySessionRepository();
  private final CreateSession createSession =
      new CreateSession(new StrategyCatalog(new Random(1)), repository, clock, 2, 5);
  private final GetSession getSession = new GetSession(repository);

  @Test
  void createsASessionWithThoseStrategiesInStateCreated() {
    Session session = createSession.execute("rule-based", "random");

    assertThat(session.state()).isEqualTo(SimulationState.CREATED);
    assertThat(session.strategyX()).isEqualTo(new StrategyName("rule-based"));
    assertThat(session.strategyO()).isEqualTo(new StrategyName("random"));
    assertThat(session.createdAt()).isEqualTo(clock.instant());
    assertThat(getSession.execute(session.id())).isSameAs(session);
  }

  @Test
  void twoCreatesAreTwoIndependentSessions() {
    assertThat(createSession.execute("random", "random").id())
        .isNotEqualTo(createSession.execute("random", "random").id());
  }

  @Test
  void anUnknownStrategyCreatesNothingAndReservesNoSlot() {
    assertThatThrownBy(() -> createSession.execute("minimax", "random"))
        .isInstanceOf(UnknownStrategyException.class);
    assertThatThrownBy(() -> createSession.execute("random", null))
        .isInstanceOf(UnknownStrategyException.class);

    assertThat(repository.activeCount()).isZero();
  }

  @Test
  void theRunningSessionLimitRefusesTheNextCreate() {
    createSession.execute("random", "random");
    createSession.execute("random", "random");

    assertThatThrownBy(() -> createSession.execute("random", "random"))
        .isInstanceOf(SessionLimitReachedException.class);
    assertThat(repository.activeCount()).isEqualTo(2);
  }

  @Test
  void anUnknownIdIsTheSameNotFoundForEveryId() {
    UUID a = UUID.randomUUID();
    UUID b = UUID.randomUUID();

    Throwable first = catchNotFound(a);
    Throwable second = catchNotFound(b);

    assertThat(first.getMessage()).isEqualTo(second.getMessage()).doesNotContain(a.toString());
  }

  private Throwable catchNotFound(UUID id) {
    try {
      getSession.execute(id);
    } catch (SessionNotFoundException e) {
      return e;
    }
    throw new AssertionError("expected SessionNotFoundException");
  }
}
