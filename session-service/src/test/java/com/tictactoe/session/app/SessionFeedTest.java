package com.tictactoe.session.app;

import static com.tictactoe.session.domain.SessionFixtures.T0;
import static com.tictactoe.session.domain.SessionFixtures.confirmation;
import static com.tictactoe.session.domain.SessionFixtures.running;
import static com.tictactoe.session.domain.SessionFixtures.withMoves;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tictactoe.session.domain.Cell;
import com.tictactoe.session.domain.Confirmation;
import com.tictactoe.session.domain.ErrorReason;
import com.tictactoe.session.domain.GameStatus;
import com.tictactoe.session.domain.MoveOrigin;
import com.tictactoe.session.domain.Player;
import com.tictactoe.session.domain.Session;
import com.tictactoe.session.domain.SessionFixtures;
import com.tictactoe.session.domain.SessionNotFoundException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

class SessionFeedTest {

  /** X O X / X O O / O X X — a draw in nine moves. */
  private static final int[][] DRAW = {
    {0, 0}, {0, 1}, {0, 2}, {1, 1}, {1, 0}, {1, 2}, {2, 1}, {2, 0}, {2, 2}
  };

  private final SessionFeed feed = new SessionFeed();

  /** Records what it receives; can be told to fail on send. */
  static final class Recorder implements FeedSubscriber {
    final List<FeedEvent> events = new CopyOnWriteArrayList<>();
    final CountDownLatch completed = new CountDownLatch(1);
    volatile boolean failOnSend;

    @Override
    public void send(FeedEvent event) throws Exception {
      if (failOnSend) {
        throw new java.io.IOException("client gone");
      }
      events.add(event);
    }

    @Override
    public void complete() {
      completed.countDown();
    }

    List<Integer> moveSeqs() {
      return events.stream()
          .filter(e -> e instanceof FeedEvent.Move)
          .map(e -> ((FeedEvent.Move) e).move().seq())
          .toList();
    }

    boolean isCompleted() {
      return completed.getCount() == 0;
    }
  }

  @Test
  void subscribeReplaysTheConfirmedMovesAfterTheLastSeenOne() {
    Session session = withMoves(running(), DRAW[0], DRAW[1], DRAW[2]);
    Recorder all = new Recorder();
    Recorder fromTwo = new Recorder();

    feed.subscribe(session.id(), 0, () -> session, all);
    feed.subscribe(session.id(), 2, () -> session, fromTwo);

    assertThat(all.moveSeqs()).containsExactly(1, 2, 3);
    assertThat(fromTwo.moveSeqs()).containsExactly(3);
    assertThat(all.isCompleted()).isFalse();
  }

  @Test
  void closeAllEndsEveryOpenStreamWithNoEventSoShutdownNeverWaitsOnThem() {
    Session first = withMoves(running(), DRAW[0]);
    Session second = running();
    Recorder a = new Recorder();
    Recorder b = new Recorder();
    Recorder c = new Recorder();
    feed.subscribe(first.id(), 1, () -> first, a);
    feed.subscribe(first.id(), 1, () -> first, b);
    feed.subscribe(second.id(), 0, () -> second, c);

    feed.closeAll();

    assertThat(List.of(a, b, c)).allMatch(Recorder::isCompleted);
    assertThat(a.events).isEmpty();
    assertThat(c.events).isEmpty();
  }

  @Test
  void aLastSeenAboveTheLastMoveReplaysNothing() {
    Session session = withMoves(running(), DRAW[0]);
    Recorder r = new Recorder();

    feed.subscribe(session.id(), 7, () -> session, r);

    assertThat(r.events).isEmpty();
  }

  @Test
  void liveMovesFollowTheReplay() {
    AtomicReference<Session> store = new AtomicReference<>(withMoves(running(), DRAW[0]));
    Recorder r = new Recorder();
    feed.subscribe(store.get().id(), 0, store::get, r);

    feed.publishMove(store.get().id(), () -> store.updateAndGet(s -> next(s)));

    assertThat(r.moveSeqs()).containsExactly(1, 2);
    FeedEvent.Move live = (FeedEvent.Move) r.events.getLast();
    assertThat(live.gameStatus()).isEqualTo(GameStatus.IN_PROGRESS);
    assertThat(live.move().player()).isEqualTo(Player.O);
  }

  @Test
  void aWinSendsTheMoveThenFinishedAndCompletesEverySubscriber() {
    Session four =
        withMoves(
            running(), new int[] {0, 0}, new int[] {1, 1}, new int[] {0, 1}, new int[] {2, 1});
    AtomicReference<Session> store = new AtomicReference<>(four);
    Recorder a = new Recorder();
    Recorder b = new Recorder();
    feed.subscribe(four.id(), 4, store::get, a);
    feed.subscribe(four.id(), 4, store::get, b);

    feed.publishMove(
        four.id(),
        () ->
            store.updateAndGet(s ->
                s.record(
                    SessionFixtures.xWinsTopRowMove5(s.lastBoard()), MoveOrigin.strategy(), T0)));

    for (Recorder r : List.of(a, b)) {
      assertThat(r.moveSeqs()).containsExactly(5);
      assertThat(((FeedEvent.Move) r.events.get(0)).gameStatus()).isEqualTo(GameStatus.WON);
      assertThat(r.events.get(1))
          .isEqualTo(
              new FeedEvent.Finished(
                  GameStatus.WON,
                  Player.X,
                  List.of(new Cell(0, 0), new Cell(0, 1), new Cell(0, 2))));
      assertThat(r.isCompleted()).isTrue();
    }
  }

  @Test
  void anErrorSendsErroredAndCompletesEverySubscriber() {
    AtomicReference<Session> store = new AtomicReference<>(withMoves(running(), DRAW[0]));
    Recorder r = new Recorder();
    feed.subscribe(store.get().id(), 1, store::get, r);

    feed.publishEnd(
        store.get().id(), () -> store.updateAndGet(s -> s.error(ErrorReason.gameLost(), T0)));

    assertThat(r.events).containsExactly(new FeedEvent.Errored(ErrorReason.gameLost()));
    assertThat(r.isCompleted()).isTrue();
  }

  @Test
  void subscribingToAnEndedSessionReplaysThenSendsTheTerminalEventAndCompletes() {
    Session errored =
        withMoves(running(), DRAW[0], DRAW[1]).error(ErrorReason.engineUnavailable(), T0);
    Session finished = SessionFixtures.finished();
    Recorder e = new Recorder();
    Recorder f = new Recorder();

    feed.subscribe(errored.id(), 0, () -> errored, e);
    feed.subscribe(finished.id(), 0, () -> finished, f);

    assertThat(e.moveSeqs()).containsExactly(1, 2);
    assertThat(e.events.getLast())
        .isEqualTo(new FeedEvent.Errored(ErrorReason.engineUnavailable()));
    assertThat(e.isCompleted()).isTrue();
    assertThat(f.moveSeqs()).containsExactly(1, 2, 3, 4, 5);
    assertThat(f.events.getLast()).isInstanceOf(FeedEvent.Finished.class);
    assertThat(((FeedEvent.Move) f.events.get(4)).gameStatus()).isEqualTo(GameStatus.WON);
    assertThat(((FeedEvent.Move) f.events.get(3)).gameStatus()).isEqualTo(GameStatus.IN_PROGRESS);
    assertThat(f.isCompleted()).isTrue();
  }

  @Test
  void anUnknownSessionIsRefusedBeforeAnythingIsSent() {
    Recorder r = new Recorder();

    assertThatThrownBy(() ->
            feed.subscribe(
                java.util.UUID.randomUUID(),
                0,
                () -> {
                  throw new SessionNotFoundException();
                },
                r))
        .isInstanceOf(SessionNotFoundException.class);
    assertThat(r.events).isEmpty();
  }

  @Test
  void aFailedSendDropsOnlyThatSubscriber() {
    AtomicReference<Session> store = new AtomicReference<>(withMoves(running(), DRAW[0]));
    Recorder healthy = new Recorder();
    Recorder broken = new Recorder();
    feed.subscribe(store.get().id(), 1, store::get, healthy);
    feed.subscribe(store.get().id(), 1, store::get, broken);
    broken.failOnSend = true;

    feed.publishMove(store.get().id(), () -> store.updateAndGet(s -> next(s)));
    broken.failOnSend = false;
    feed.publishMove(store.get().id(), () -> store.updateAndGet(s -> next(s)));

    assertThat(healthy.moveSeqs()).containsExactly(2, 3);
    assertThat(broken.moveSeqs()).isEmpty();
  }

  @Test
  void sessionsDoNotSeeEachOthersMoves() {
    AtomicReference<Session> a = new AtomicReference<>(running());
    AtomicReference<Session> b = new AtomicReference<>(running());
    Recorder ra = new Recorder();
    Recorder rb = new Recorder();
    feed.subscribe(a.get().id(), 0, a::get, ra);
    feed.subscribe(b.get().id(), 0, b::get, rb);

    feed.publishMove(a.get().id(), () -> a.updateAndGet(s -> next(s)));
    feed.publishMove(a.get().id(), () -> a.updateAndGet(s -> next(s)));
    feed.publishMove(b.get().id(), () -> b.updateAndGet(s -> next(s)));

    assertThat(ra.moveSeqs()).containsExactly(1, 2);
    assertThat(rb.moveSeqs()).containsExactly(1);
  }

  @Test
  void anUnsubscribedClientGetsNoFurtherEventsWhileOthersDo() {
    AtomicReference<Session> store = new AtomicReference<>(running());
    Recorder leaving = new Recorder();
    Recorder staying = new Recorder();
    feed.subscribe(store.get().id(), 0, store::get, leaving);
    feed.unsubscribe(store.get().id(), leaving);
    feed.subscribe(store.get().id(), 0, store::get, staying);

    feed.publishMove(store.get().id(), () -> store.updateAndGet(s -> next(s)));

    assertThat(leaving.events).isEmpty();
    assertThat(staying.moveSeqs()).containsExactly(1);
  }

  @RepeatedTest(25)
  void aSubscriberJoiningDuringPublishingSeesEveryMoveExactlyOnce() throws Exception {
    AtomicReference<Session> store = new AtomicReference<>(running());
    List<Recorder> recorders = new CopyOnWriteArrayList<>();
    CountDownLatch go = new CountDownLatch(1);
    try (ExecutorService pool = Executors.newFixedThreadPool(8)) {
      pool.submit(() -> {
        go.await();
        for (int i = 0; i < DRAW.length; i++) {
          feed.publishMove(store.get().id(), () -> store.updateAndGet(s -> next(s)));
          Thread.onSpinWait();
        }
        return null;
      });
      for (int i = 0; i < 6; i++) {
        pool.submit(() -> {
          go.await();
          Thread.sleep(0, ThreadLocalRandom.current().nextInt(200_000));
          Recorder r = new Recorder();
          recorders.add(r);
          feed.subscribe(store.get().id(), 0, store::get, r);
          return null;
        });
      }
      go.countDown();
      pool.shutdown();
      assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
    }

    assertThat(recorders).hasSize(6);
    for (Recorder r : recorders) {
      assertThat(r.moveSeqs()).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9);
      assertThat(r.events.getLast()).isInstanceOf(FeedEvent.Finished.class);
      assertThat(r.isCompleted()).isTrue();
    }
  }

  /** Records the next move of the nine-move draw. */
  private static Session next(Session s) {
    int seq = s.confirmedMoves().size() + 1;
    int[] cell = DRAW[seq - 1];
    Confirmation c = confirmation(s.lastBoard(), seq, cell[0], cell[1]);
    if (seq == 9) {
      c = new Confirmation(c.seq(), c.player(), c.cell(), c.board(), GameStatus.DRAW, null, null);
    }
    return s.record(c, MoveOrigin.strategy(), T0.plusSeconds(seq));
  }
}
