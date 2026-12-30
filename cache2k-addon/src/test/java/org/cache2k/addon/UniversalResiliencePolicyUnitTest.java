// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.addon;

import org.assertj.core.data.Offset;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.CacheEntry;
import org.jspecify.annotations.Nullable;
import org.cache2k.api.io.ExceptionPropagator;
import org.cache2k.api.io.LoadExceptionInfo;
import org.cache2k.api.io.ResiliencePolicy;
import org.cache2k.api.operation.TimeReference;
import org.junit.jupiter.api.Test;

import java.util.Objects;
import java.util.concurrent.TimeUnit;

import static java.util.concurrent.TimeUnit.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Unit test without cache for default resilience policy.
 *
 * @author Jens Wilke
 * @see UniversalResiliencePolicy
 */
@SuppressWarnings({"rawtypes", "unchecked"})
public class UniversalResiliencePolicyUnitTest {

  static final CacheEntry DUMMY_ENTRY = new CacheEntry() {
    @Override
    public Object getKey() {
      return this;
    }

    @Override
    public Object getValue() {
      return this;
    }

    @Override
    public @Nullable LoadExceptionInfo getExceptionInfo() {
      return null;
    }
  };

  static final ExceptionPropagator DUMMY_PROPAGATOR = loadExceptionInfo -> new RuntimeException();

  @Test
  public void testBackoffPower() {
    assertThat(10 * Math.pow(1.5, 0)).isCloseTo(10, Offset.offset(0.1));
    assertThat(10 * Math.pow(1.5, 1)).isCloseTo(15, Offset.offset(0.1));
    assertThat(10 * Math.pow(1.5, 2)).isCloseTo(22.5, Offset.offset(0.1));
  }

  /**
   * Suppress duration defaults to expiry if not set.
   */
  @Test
  public void testDefaultSuppressDuration() {
    UniversalResiliencePolicy p = getDefaultResiliencePolicy10000();
    assertThat(p.getResilienceDuration()).isEqualTo(100000);
  }

  private UniversalResiliencePolicy getDefaultResiliencePolicy10000() {
    UniversalResiliencePolicy p = policy(builder().expireAfterWrite(100000, TimeUnit.MILLISECONDS));
    Objects.requireNonNull(p);
    return p;
  }

  /**
   * Max retry interval is expiry time.
   */
  @Test
  public void testDefaultMaxRetryInterval() {
    UniversalResiliencePolicy p = getDefaultResiliencePolicy10000();
    assertThat(p.getMaxRetryInterval()).isEqualTo(100000);
  }

  /**
   * 10% of expireAfter or resilienceDuration write
   */
  @Test
  public void testDefaultRetryInterval() {
    UniversalResiliencePolicy p = getDefaultResiliencePolicy10000();
    assertThat(p.getRetryInterval()).isEqualTo(10000);
  }

  /**
   * Expiry 240s, resilience duration 30s.
   */
  @Test
  public void testWithExpiryAndResilienceDuration() {
    UniversalResiliencePolicy p = policy(builder()
      .expireAfterWrite(240000, MILLISECONDS)
      .with(UniversalResilienceConfig.class, b -> b
        .resilienceDuration(30000, MILLISECONDS)
      )
    );
    assertThat(p).isNotNull();
    assertThat(p.getResilienceDuration()).isEqualTo(30000);
    assertThat(p.getRetryInterval()).isEqualTo(3000);
    assertThat(p.getMaxRetryInterval()).isEqualTo(30000);
  }

  private static Cache2kBuilder<?, ?> builder() {
    return Cache2kBuilder.forUnknownTypes();
  }

  private static @Nullable UniversalResiliencePolicy policy(Cache2kBuilder builder) {
    ResiliencePolicy policy =
      UniversalResilienceSupplier.supplyPolicy(TimeReference.DEFAULT, builder.config());
    if (policy instanceof UniversalResiliencePolicy) {
      return (UniversalResiliencePolicy) policy;
    }
    return null;
  }

  /**
   * Expiry 240s, resilience duration 30s.
   */
  @Test
  public void testWithExpiryAndResilienceDuration10Min30Sec() {
    UniversalResiliencePolicy p = policy(builder()
      .expireAfterWrite(10, MINUTES)
      .with(
        UniversalResilienceConfig.class, b -> b
          .resilienceDuration(30, SECONDS)
      )
    );
    assertThat(p).isNotNull();
    assertThat(p.getResilienceDuration()).isEqualTo(30000);
    assertThat(p.getRetryInterval()).isEqualTo(3000);
    assertThat(p.getMaxRetryInterval()).isEqualTo(30000);
  }

  /**
   * Expiry 240s, retry interval 10s.
   */
  @Test
  public void testWithExpiryAndRetryInterval() {
    UniversalResiliencePolicy p = policy(builder()
      .expireAfterWrite(240000, MILLISECONDS)
      .with(UniversalResilienceConfig.class, b -> b
        .retryInterval(10000, MILLISECONDS)
      )
    );
    assertThat(p).isNotNull();
    assertThat(p.getResilienceDuration()).isEqualTo(240000);
    assertThat(p.getRetryInterval()).isEqualTo(10000);
    assertThat(p.getMaxRetryInterval()).isEqualTo(10000);
  }

  /**
   * Expiry 240s, max retry interval 10s.
   */
  @Test
  public void testWithExpiryAndMaxRetryInterval() {
    UniversalResiliencePolicy p = policy(builder()
      .expireAfterWrite(240000, MILLISECONDS)
      .with(UniversalResilienceConfig.class, b -> b
        .maxRetryInterval(10000, MILLISECONDS)
      )
    );
    assertThat(p).isNotNull();
    assertThat(p.getResilienceDuration()).isEqualTo(240000);
    assertThat(p.getRetryInterval()).isEqualTo(10000);
    assertThat(p.getMaxRetryInterval()).isEqualTo(10000);
  }

  @Test
  public void testCustomMultiplier() {
    UniversalResiliencePolicy p = policy(builder()
      .expireAfterWrite(10000, MILLISECONDS)
      .with(UniversalResilienceConfig.class, b -> b
        .retryInterval(100, MILLISECONDS)
        .maxRetryInterval(500, MILLISECONDS)
        .resilienceDuration(5000, MILLISECONDS)
        .backoffMultiplier(2)
      )
    );
    assertThat(p).isNotNull();
    InfoBean b = new InfoBean();
    b.setLoadTime(0);
    b.setSinceTime(0);
    long t = p.suppressExceptionUntil("key", b, DUMMY_ENTRY);
    assertThat(t).isEqualTo(100);
    b.incrementRetryCount();
    t = p.suppressExceptionUntil("key", b, DUMMY_ENTRY);
    assertThat(t).isEqualTo(200);
  }

  @Test
  public void testSuppress() {
    UniversalResiliencePolicy p = policy(builder()
      .expireAfterWrite(10000, MILLISECONDS)
      .with(UniversalResilienceConfig.class, b -> b
        .retryInterval(100, MILLISECONDS)
        .maxRetryInterval(500, MILLISECONDS)
        .resilienceDuration(5000, MILLISECONDS)
      )
    );
    assertThat(p).isNotNull();
    assertThat(p.getMultiplier()).isCloseTo(1.5, Offset.offset(0.1));
    InfoBean b = new InfoBean();
    b.setLoadTime(0);
    b.setSinceTime(0);
    long t = p.suppressExceptionUntil("key", b, DUMMY_ENTRY);
    assertThat(t).isEqualTo(100);
    b.incrementRetryCount();
    b.setLoadTime(107);
    t = p.suppressExceptionUntil("key", b, DUMMY_ENTRY);
    assertThat(t - b.getLoadTime()).isEqualTo(150);
    b.incrementRetryCount();
    b.setLoadTime(300);
    t = p.suppressExceptionUntil("key", b, DUMMY_ENTRY);
    assertThat(t - b.getLoadTime()).isEqualTo(225);
    b.incrementRetryCount();
    b.setLoadTime(582);
    t = p.suppressExceptionUntil("key", b, DUMMY_ENTRY);
    assertThat(t - b.getLoadTime()).isEqualTo(337);
    b.incrementRetryCount();
    b.setLoadTime(934);
    t = p.suppressExceptionUntil("key", b, DUMMY_ENTRY);
    assertThat(t - b.getLoadTime()).isEqualTo(500);
    b.incrementRetryCount();
    b.setLoadTime(1534);
    t = p.suppressExceptionUntil("key", b, DUMMY_ENTRY);
    assertThat(t - b.getLoadTime()).isEqualTo(500);
  }

  @Test
  public void testCache() {
    UniversalResiliencePolicy p = policy(builder()
      .expireAfterWrite(10000, MILLISECONDS)
      .with(UniversalResilienceConfig.class, b -> b
        .retryInterval(100, MILLISECONDS)
        .maxRetryInterval(500, MILLISECONDS)
        .resilienceDuration(5000, MILLISECONDS)
      )
    );
    assertThat(p).isNotNull();
    assertThat(p.getMultiplier()).isCloseTo(1.5, Offset.offset(0.1));
    InfoBean b = new InfoBean();
    b.setLoadTime(0);
    b.setSinceTime(0);
    long t = p.retryLoadAfter("key", b);
    assertThat(t).isEqualTo(100);
    b.incrementRetryCount();
    b.setLoadTime(107);
    t = p.retryLoadAfter("key", b);
    assertThat(t - b.getLoadTime()).isEqualTo(150);
    b.incrementRetryCount();
    b.incrementRetryCount();
    b.incrementRetryCount();
    b.incrementRetryCount();
    b.incrementRetryCount();
    b.setLoadTime(0);
    t = p.retryLoadAfter("key", b);
    assertThat(t).isEqualTo(500);
  }

  /**
   * Retry interval is constant, not more than the maximum retry interval.
   */
  @Test
  public void constructWithResilienceDurationAndRetryInterval() {
    UniversalResiliencePolicy p = new UniversalResiliencePolicy(10_000, 1_000);
    assertThat(p.getRetryInterval()).isEqualTo(1_000);
    assertThat(p.getMaxRetryInterval()).isEqualTo(1_000);
    InfoBean b = new InfoBean();
    b.setLoadTime(100);
    assertThat(p.retryLoadAfter("key", b)).isEqualTo(1_100);
    b.incrementRetryCount();
    assertThat(p.retryLoadAfter("key", b)).isEqualTo(1_100);
  }

  @Test
  public void multiplierBelowOneRejected() {
    assertThatCode(() -> new UniversalResiliencePolicy(10_000, 1_000, 1_000, 0.5))
      .isInstanceOf(IllegalArgumentException.class);
  }

  /**
   * A resilience duration or retry interval of 0 or {@code Long.MAX_VALUE} is returned
   * as is, which means no suppression or retry, or forever.
   */
  @Test
  public void noResilienceAndNoRetry() {
    InfoBean b = new InfoBean();
    b.setLoadTime(100);
    UniversalResiliencePolicy p = new UniversalResiliencePolicy(0, 0);
    assertThat(p.suppressExceptionUntil("key", b, DUMMY_ENTRY)).isEqualTo(0);
    assertThat(p.retryLoadAfter("key", b)).isEqualTo(0);
    p = new UniversalResiliencePolicy(Long.MAX_VALUE, Long.MAX_VALUE);
    assertThat(p.suppressExceptionUntil("key", b, DUMMY_ENTRY)).isEqualTo(Long.MAX_VALUE);
    assertThat(p.retryLoadAfter("key", b)).isEqualTo(Long.MAX_VALUE);
  }

  @SuppressWarnings("unused")
  static class InfoBean implements LoadExceptionInfo {

    private int retryCount;
    private Throwable exception = new Throwable();
    private long loadTime;
    private long sinceTime;
    private long until;

    @Override
    public Object getKey() { return this; }

    @Override
    public Object getValue() {
      return null;
    }

    @Override
    public ExceptionPropagator getExceptionPropagator() { return DUMMY_PROPAGATOR; }

    public void incrementRetryCount() {
      retryCount++;
    }

    @Override
    public Throwable getException() {
      return exception;
    }

    @Override
    public long getLoadTime() {
      return loadTime;
    }

    @Override
    public int getRetryCount() {
      return retryCount;
    }

    @Override
    public long getSinceTime() {
      return sinceTime;
    }

    @Override
    public long getUntil() {
      return until;
    }

    public void setException(Throwable exception) {
      this.exception = exception;
    }

    public void setLoadTime(long loadTime) {
      this.loadTime = loadTime;
    }

    public void setRetryCount(int retryCount) {
      this.retryCount = retryCount;
    }

    public void setSinceTime(long sinceTime) {
      this.sinceTime = sinceTime;
    }

    public void setUntil(long until) {
      this.until = until;
    }
  }

}
