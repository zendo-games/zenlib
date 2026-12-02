package com.zendogames.zenlib.input;

import com.badlogic.gdx.controllers.Controller;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.TimeUtils;
import com.badlogic.gdx.utils.async.AsyncExecutor;
import com.badlogic.gdx.utils.async.AsyncResult;
import com.zendogames.zenlib.Log;

import java.util.function.Supplier;

/**
 * A controller source whose first call runs on a worker thread, for a source that can block while it
 * starts: gdx-controllers on the desktop loads SDL in its first call, and on some Windows machines
 * SDL's DirectInput scan takes tens of seconds. Until that call returns, {@link #get} answers an empty
 * list, so the game runs without gamepads and they appear when the source is ready.
 * <p>
 * The wrapped source is called once on the worker, then only by the thread that calls {@link #get}
 * (the render thread), never by both at once. Nothing else may touch what the source starts
 * (gdx-controllers' {@code Controllers}) before {@link #isReady}.
 */
public final class BackgroundControllers implements Supplier<Array<Controller>> {

    private static final String TAG = "Input";
    private static final String THREAD_NAME = "zenlib-gamepads";

    private final Supplier<Array<Controller>> source;
    private final Array<Controller> none = new Array<>(0);

    private AsyncExecutor executor;
    private AsyncResult<Array<Controller>> pending;
    private RuntimeException failure;
    private long startedAt;
    private boolean ready;

    public BackgroundControllers(Supplier<Array<Controller>> source) {
        this.source = source;
    }

    /** True once the first call has returned; from then on {@link #get} is the source's own. */
    public boolean isReady() {
        return ready;
    }

    /**
     * The source's controllers once it has started, an empty list (never to be modified) until then.
     * The first call starts the worker. A source that failed to start throws its exception here, on
     * the caller's thread, every time.
     */
    @Override
    public Array<Controller> get() {
        if (ready) return source.get();
        if (failure != null) throw failure;

        if (pending == null) {
            startedAt = TimeUtils.millis();
            executor = new AsyncExecutor(1, THREAD_NAME);
            pending = executor.submit(source::get);
            return none;
        }
        if (!pending.isDone()) return none;

        finish();
        return source.get(); // not the worker's answer: every list the caller sees was read on its own thread
    }

    private void finish() {
        var result = pending;
        pending = null;
        executor.dispose(); // the task is over, so this returns at once and ends the thread
        executor = null;
        try {
            result.get();
        } catch (RuntimeException e) {
            // AsyncResult wraps what the task threw; hand the caller the source's own exception
            failure = (e.getCause() instanceof RuntimeException cause) ? cause : e;
            throw failure;
        }
        ready = true;
        Log.info(TAG, "gamepads ready after %d ms", TimeUtils.millis() - startedAt);
    }
}
