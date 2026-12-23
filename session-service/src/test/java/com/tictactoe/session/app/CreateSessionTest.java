package com.tictactoe.session.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tictactoe.session.adapters.out.memory.InMemorySessionRepository;
import com.tictactoe.session.domain.LanguageModelNotAllowedException;
import com.tictactoe.session.domain.LanguageModelNotOfferedException;
import com.tictactoe.session.domain.ModelSessionLimitReachedException;
import com.tictactoe.session.domain.ModelUnavailableException;
import com.tictactoe.session.domain.MutableClock;
import com.tictactoe.session.domain.Session;
import com.tictactoe.session.domain.SessionLimitReachedException;
import com.tictactoe.session.domain.SessionNotFoundException;
import com.tictactoe.session.domain.SimulationState;
import com.tictactoe.session.domain.StrategyName;
import com.tictactoe.session.domain.UnknownStrategyException;
import com.tictactoe.session.domain.strategy.CatalogFixtures;
import com.tictactoe.session.domain.strategy.Strategy;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CreateSessionTest {

  private final MutableClock clock = MutableClock.at("2026-01-01T00:00:00Z");
  private final InMemorySessionRepository repository = new InMemorySessionRepository();
  private final CreateSession createSession =
      new CreateSession(CatalogFixtures.withoutModels(new Random(1)), repository, clock, 2, 5);
  private final Strategy modelA = (board, me) -> null;
  private final Strategy modelB = (board, me) -> null;
  private final CreateSession withKey =
      new CreateSession(
          CatalogFixtures.withModels(new Random(1), modelA, modelB), repository, clock, 100, 2);
  private final GetSession getSession = new GetSession(repository);

  @Test
  void createsASessionWithThoseStrategiesInStateCreated() {
    Session session = createSession.execute("rule-based", null, "random", null);

    assertThat(session.state()).isEqualTo(SimulationState.CREATED);
    assertThat(session.strategyX()).isEqualTo(new StrategyName("rule-based"));
    assertThat(session.strategyO()).isEqualTo(new StrategyName("random"));
    assertThat(session.createdAt()).isEqualTo(clock.instant());
    assertThat(getSession.execute(session.id())).isSameAs(session);
  }

  @Test
  void twoCreatesAreTwoIndependentSessions() {
    assertThat(createSession.execute("random", null, "random", null).id())
        .isNotEqualTo(createSession.execute("random", null, "random", null).id());
  }

  @Test
  void anUnknownStrategyCreatesNothingAndReservesNoSlot() {
    assertThatThrownBy(() -> createSession.execute("minimax", null, "random", null))
        .isInstanceOf(UnknownStrategyException.class);
    assertThatThrownBy(() -> createSession.execute("random", null, "", null))
        .isInstanceOf(UnknownStrategyException.class);

    assertThat(repository.activeCount()).isZero();
  }

  @Test
  void aMissingStrategyGetsThatPlayersDefault() {
    Session neither = createSession.execute(null, null, null, null);
    Session onlyO = createSession.execute(null, null, "rule-based", null);

    assertThat(neither.strategyX()).isEqualTo(new StrategyName("rule-based"));
    assertThat(neither.strategyO()).isEqualTo(new StrategyName("random"));
    assertThat(onlyO.strategyX()).isEqualTo(new StrategyName("rule-based"));
    assertThat(onlyO.strategyO()).isEqualTo(new StrategyName("rule-based"));
  }

  @Test
  void theRunningSessionLimitRefusesTheNextCreate() {
    createSession.execute("random", null, "random", null);
    createSession.execute("random", null, "random", null);

    assertThatThrownBy(() -> createSession.execute("random", null, "random", null))
        .isInstanceOf(SessionLimitReachedException.class);
    assertThat(repository.activeCount()).isEqualTo(2);
  }

  @Test
  void theModelStrategyWithoutAKeyIsRefusedBeforeAnUnknownStrategyAndCreatesNothing() {
    assertThatThrownBy(() -> createSession.execute("minimax", null, "model", "test/model-a"))
        .isInstanceOf(ModelUnavailableException.class)
        .hasMessage("No model provider key is configured.");
    assertThatThrownBy(() -> createSession.execute("model", null, "random", null))
        .isInstanceOf(ModelUnavailableException.class);

    assertThat(repository.activeCount()).isZero();
  }

  @Test
  void aModelPlayerGetsTheChosenLanguageModel() {
    Session session = withKey.execute("model", "test/model-b", "random", null);

    assertThat(session.strategyX()).isEqualTo(StrategyName.MODEL);
    assertThat(session.languageModelX()).isEqualTo(CatalogFixtures.MODEL_B);
    assertThat(session.languageModelO()).isNull();
    assertThat(repository.modelCount()).isEqualTo(1);
  }

  @Test
  void modelAgainstModelKeepsADifferentLanguageModelPerPlayer() {
    Session session = withKey.execute("model", "test/model-a", "model", "test/model-b");

    assertThat(session.languageModelOf(com.tictactoe.session.domain.Player.X))
        .isEqualTo(CatalogFixtures.MODEL_A);
    assertThat(session.languageModelOf(com.tictactoe.session.domain.Player.O))
        .isEqualTo(CatalogFixtures.MODEL_B);
  }

  @Test
  void aMissingLanguageModelIsRefusedAndNeverDefaulted() {
    assertThatThrownBy(() -> withKey.execute("model", null, "random", null))
        .isInstanceOfSatisfying(
            LanguageModelNotOfferedException.class,
            e ->
                assertThat(e.availableLanguageModels())
                    .containsExactly("test/model-a", "test/model-b"));
    assertThat(repository.activeCount()).isZero();
  }

  @Test
  void anUnofferedLanguageModelIsRefused() {
    assertThatThrownBy(() -> withKey.execute("random", null, "model", "test/model-z"))
        .isInstanceOf(LanguageModelNotOfferedException.class);
    assertThatThrownBy(() -> withKey.execute("model", "Test/Model-A", "random", null))
        .isInstanceOf(LanguageModelNotOfferedException.class);
    assertThat(repository.activeCount()).isZero();
  }

  @Test
  void aLanguageModelForANonModelStrategyIsRefused() {
    assertThatThrownBy(() -> withKey.execute("random", "test/model-a", "rule-based", null))
        .isInstanceOf(LanguageModelNotAllowedException.class);
    assertThat(repository.activeCount()).isZero();
  }

  @Test
  void notOfferedForEitherPlayerIsCheckedBeforeNotAllowed() {
    assertThatThrownBy(() -> withKey.execute("random", "test/model-a", "model", "test/model-z"))
        .isInstanceOf(LanguageModelNotOfferedException.class);
  }

  @Test
  void theModelSessionLimitRefusesTheNextModelCreateButNotOthers() {
    withKey.execute("model", "test/model-a", "random", null);
    withKey.execute("random", null, "model", "test/model-a");

    assertThatThrownBy(() -> withKey.execute("model", "test/model-a", "random", null))
        .isInstanceOf(ModelSessionLimitReachedException.class);
    withKey.execute("random", null, "rule-based", null);
    assertThat(repository.modelCount()).isEqualTo(2);
    assertThat(repository.activeCount()).isEqualTo(3);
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
