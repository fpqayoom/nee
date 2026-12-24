package com.adiraimaji.customkeyboard.suggestions;

import android.os.Handler;
import android.os.Looper;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/** Runs suggestion queries off the main thread and delivers the result back
    on it.

    Typing is much faster than a dictionary scan on a slow phone, so queries
    are coalesced: every [submit] bumps a generation counter and a query that
    is no longer the newest one is dropped, either before it starts or before
    its result is delivered. The UI therefore never shows suggestions for a
    word that has already been replaced. */
public final class SuggestionWorker
{
  public interface Job<T>
  {
    /** Runs on the worker thread. Must not touch views. */
    T run() throws Exception;
  }

  public interface Done<T>
  {
    /** Runs on the main thread, only for the newest submitted job. */
    void done(T result);
  }

  private final ExecutorService _exec;
  private final Handler _main;
  private volatile int _generation = 0;

  public SuggestionWorker()
  {
    _main = new Handler(Looper.getMainLooper());
    _exec = Executors.newSingleThreadExecutor(new ThreadFactory()
        {
          public Thread newThread(Runnable r)
          {
            Thread t = new Thread(r, "suggestions");
            t.setPriority(Thread.NORM_PRIORITY - 1);
            t.setDaemon(true);
            return t;
          }
        });
  }

  /** Invalidate everything that is queued or running. */
  public void cancel_all()
  {
    _generation++;
  }

  public <T> void submit(final Job<T> job, final Done<T> done)
  {
    final int gen = ++_generation;
    _exec.execute(new Runnable()
        {
          public void run()
          {
            if (gen != _generation)
              return;
            final T r;
            try { r = job.run(); }
            catch (Throwable e) { return; }
            if (gen != _generation)
              return;
            _main.post(new Runnable()
                {
                  public void run()
                  {
                    if (gen == _generation)
                      done.done(r);
                  }
                });
          }
        });
  }

  /** Run [r] once on the worker thread, never dropped. Used for loading. */
  public void run_background(Runnable r)
  {
    _exec.execute(r);
  }

  public void shutdown()
  {
    _generation++;
    _exec.shutdownNow();
  }
}
