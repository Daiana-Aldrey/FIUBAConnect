package ar.edu.uba.fiuba.connect.reviews.community;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;
class CommunityGuideSourceTest {
 static class Time extends Clock {
  Instant now=Instant.parse("2026-11-01T12:00:00Z");
  public ZoneId getZone(){return ZoneOffset.UTC;} public Clock withZone(ZoneId zone){return this;} public Instant instant(){return now;}
  void advance(long seconds){now=now.plusSeconds(seconds);}
 }
 @Test void cachesBacksOffRetainsThenExpiresAndRecovers() {
  var clock=new Time(); var calls=new AtomicInteger();
  var source=new CommunityGuideSource(()->{int n=calls.incrementAndGet(); if(n>1 && n<5)throw new IllegalStateException();return "<h2>Redes (TA048)</h2><p>Texto</p>";},clock);
  var first=source.read(); assertEquals("available",first.status()); source.read(); assertEquals(1,calls.get());
  clock.advance(300); var stale=source.read(); assertEquals("stale",stale.status()); assertEquals(first.fetchedAt(),stale.fetchedAt());
  source.read(); assertEquals(2,calls.get()); clock.advance(60); source.read(); assertEquals(3,calls.get());
  clock.advance(86401); assertEquals("unavailable",source.read().status());
  clock.advance(60); assertEquals("available",source.read().status());
 }
 @Test void initialFailureIsUnavailableAndDoesNotRetryImmediately() {
  var calls=new AtomicInteger(); var source=new CommunityGuideSource(()->{calls.incrementAndGet();return "Login";},new Time());
  assertNull(source.read().document()); assertEquals("unavailable",source.read().status()); assertEquals(1,calls.get());
 }
}
