package dev.cadence.metal.net;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

/**
 * Cadence: a diagnostic for "fine fps, but the connection feels bad". Off unless -Dcadence.netprobe=true or the file
 * config/cadence-netprobe exists at launch (NetProbeMixinPlugin). Writes one line a second, and a line at once for each
 * spike, to logs/cadence-netprobe.log:
 * <ul>
 * <li>in: packets and KB the server sent, the longest gap between two arriving (the server or the network stalling);</li>
 * <li>queue: how long arrived packets waited for the render thread to handle them (Cadence or the game stalling);</li>
 * <li>handle: render-thread time spent handling them, and the slowest packet type;</li>
 * <li>out: packets sent, how long they waited for the network thread, sends left unflushed;</li>
 * <li>frame/tick: frames, the longest frame, client ticks and the longest; sound: time in SoundManager.tick and play
 * (the Apple sound engine runs under them);</li>
 * <li>net: time in Cadence's native decryption/decompression (network thread); ping: the server's latency figure.</li>
 * </ul>
 */
public final class NetProbe {
	public static volatile boolean ON;
	private static final long MS = 1_000_000L;
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

	// network thread
	private static final LongAdder IN_PACKETS = new LongAdder(), IN_BYTES = new LongAdder();
	private static final AtomicLong LAST_ARRIVAL = new AtomicLong(), MAX_GAP = new AtomicLong();
	private static final ConcurrentHashMap<Class<?>, LongAdder> IN_TYPES = new ConcurrentHashMap<>();
	private static final ConcurrentLinkedQueue<Long> ARRIVALS = new ConcurrentLinkedQueue<>(), SENDS = new ConcurrentLinkedQueue<>();
	private static final LongAdder NET_NANOS = new LongAdder();
	private static final AtomicLong OUT_WAIT_MAX = new AtomicLong();
	private static final LongAdder OUT_WAIT_SUM = new LongAdder(), OUT_WRITTEN = new LongAdder();
	private static final ConcurrentLinkedQueue<String> EVENTS = new ConcurrentLinkedQueue<>();

	// render thread
	private static long queueSum, queueMax, handled, handleNanos, handleStart, frames, frameMax, frameStart, ticks, tickMax,
		tickStart, soundNanos, soundStart, soundMax, outPackets, unflushed, secondStart;
	private static Class<?> handleType;
	private static final Map<Class<?>, long[]> HANDLE_TYPES = new HashMap<>();
	private static BufferedWriter out;

	private NetProbe() {
	}

	private static long now() {
		return System.nanoTime();
	}

	private static void event(String text) {
		EVENTS.add(LocalTime.now().format(TIME) + " ! " + text);
	}

	// ---- network thread ----

	/** Connection.channelRead0: a packet decoded from the server. */
	public static void arrived(Object packet) {
		long t = now();
		IN_PACKETS.increment();
		IN_TYPES.computeIfAbsent(packet.getClass(), c -> new LongAdder()).increment();
		long last = LAST_ARRIVAL.getAndSet(t);
		if (last != 0) {
			long gap = t - last;
			MAX_GAP.accumulateAndGet(gap, Math::max);
			if (gap > 250 * MS) event("no packets from the server for " + gap / MS + " ms (then " + name(packet.getClass()) + ")");
		}
	}

	/** Bytes off the wire (FastDecrypt, or the frame decoder's input). */
	public static void bytes(int n) {
		IN_BYTES.add(n);
	}

	/** Native decryption/decompression time. */
	public static void netTime(long nanos) {
		NET_NANOS.add(nanos);
		if (nanos > 20 * MS) event("native decrypt/inflate took " + nanos / MS + " ms");
	}

	/** PacketProcessor.ListenerAndPacket made: queued for the render thread. */
	public static void queued() {
		ARRIVALS.add(now());
	}

	/** Connection.doSendPacket: the network thread writes a packet the game sent. */
	public static void written() {
		Long t = SENDS.poll();
		if (t == null) return;
		long wait = now() - t;
		OUT_WRITTEN.increment();
		OUT_WAIT_SUM.add(wait);
		OUT_WAIT_MAX.accumulateAndGet(wait, Math::max);
		if (wait > 30 * MS) event("an outgoing packet waited " + wait / MS + " ms for the network thread");
	}

	// ---- render thread ----

	/** Connection.send (the game sending a packet; any thread, mostly render). */
	public static void sending(Object packet, boolean flush) {
		SENDS.add(now());
		outPackets++;
		if (!flush) unflushed++;
	}

	public static void handleStart(Object packet) {
		Long t = ARRIVALS.poll();
		long n = now();
		if (t != null) {
			long wait = n - t;
			queueSum += wait;
			queueMax = Math.max(queueMax, wait);
			if (wait > 50 * MS) event(name(packet.getClass()) + " waited " + wait / MS + " ms to be handled");
		}
		handleType = packet.getClass();
		handleStart = n;
	}

	public static void handleEnd() {
		if (handleStart == 0) return;
		long d = now() - handleStart;
		handleStart = 0;
		handled++;
		handleNanos += d;
		long[] s = HANDLE_TYPES.computeIfAbsent(handleType, c -> new long[2]);
		s[0] += d;
		s[1] = Math.max(s[1], d);
		if (d > 10 * MS) event("handling " + name(handleType) + " took " + d / MS + " ms");
	}

	public static void frameStart() {
		frameStart = now();
		if (secondStart == 0) secondStart = frameStart;
	}

	public static void frameEnd() {
		long t = now();
		if (frameStart != 0) {
			long d = t - frameStart;
			frames++;
			frameMax = Math.max(frameMax, d);
			if (d > 50 * MS) event("a " + d / MS + " ms frame");
		}
		if (t - secondStart >= 1000 * MS) {
			write(t);
			secondStart = t;
		}
	}

	public static void tickStart() {
		tickStart = now();
	}

	public static void tickEnd() {
		long d = now() - tickStart;
		ticks++;
		tickMax = Math.max(tickMax, d);
		if (d > 30 * MS) event("a " + d / MS + " ms client tick");
	}

	private static int soundDepth;

	public static void soundStart() {
		if (soundDepth++ == 0) soundStart = now();
	}

	public static void soundEnd(String what) {
		if (--soundDepth > 0) return;
		soundDepth = 0;
		long d = now() - soundStart;
		soundNanos += d;
		soundMax = Math.max(soundMax, d);
		if (d > 5 * MS) event("sound " + what + " took " + d / MS + " ms");
	}

	private static String name(Class<?> c) {
		String s = c.getSimpleName();
		return s.isEmpty() ? c.getName() : s;
	}

	private static double ms(long nanos) {
		return nanos / 1e6;
	}

	private static void write(long t) {
		StringBuilder line = new StringBuilder(LocalTime.now().format(TIME));
		long in = IN_PACKETS.sumThenReset();
		line.append(String.format(" | in %d pk %d KB gap %.0f ms", in, IN_BYTES.sumThenReset() / 1024, ms(MAX_GAP.getAndSet(0))));
		line.append(String.format(" | queue avg %.1f max %.1f ms", handled == 0 ? 0 : ms(queueSum / handled), ms(queueMax)));
		Class<?> slow = null;
		long slowNanos = 0;
		for (var e : HANDLE_TYPES.entrySet()) if (e.getValue()[1] > slowNanos) { slow = e.getKey(); slowNanos = e.getValue()[1]; }
		line.append(String.format(" | handle %d in %.1f ms (slowest %s %.1f)", handled, ms(handleNanos), slow == null ? "-" : name(slow), ms(slowNanos)));
		long written = OUT_WRITTEN.sumThenReset();
		line.append(String.format(" | out %d pk wait avg %.2f max %.1f ms unflushed %d", outPackets,
			written == 0 ? 0 : ms(OUT_WAIT_SUM.sumThenReset() / written), ms(OUT_WAIT_MAX.getAndSet(0)), unflushed));
		line.append(String.format(" | %d fps max %.1f ms | %d ticks max %.1f ms | sound %.1f ms max %.1f | native net %.1f ms",
			frames, ms(frameMax), ticks, ms(tickMax), ms(soundNanos), ms(soundMax), ms(NET_NANOS.sumThenReset())));
		line.append(" | ping ").append(ping());
		// the three most frequent incoming types
		List<Map.Entry<Class<?>, LongAdder>> types = new ArrayList<>(IN_TYPES.entrySet());
		types.sort((a, b) -> Long.compare(b.getValue().sum(), a.getValue().sum()));
		line.append(" | top");
		for (int i = 0; i < Math.min(3, types.size()); i++)
			line.append(' ').append(name(types.get(i).getKey())).append('=').append(types.get(i).getValue().sum());
		IN_TYPES.clear();
		queueSum = queueMax = handled = handleNanos = frames = frameMax = ticks = tickMax = soundNanos = soundMax = outPackets = unflushed = 0;
		HANDLE_TYPES.clear();
		try {
			if (out == null) {
				Path dir = FabricLoader.getInstance().getGameDir().resolve("logs");
				Files.createDirectories(dir);
				out = Files.newBufferedWriter(dir.resolve("cadence-netprobe.log"), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
				out.write("---- " + java.time.LocalDateTime.now() + " net probe started (FastNet " + (FastNet.ON ? "on" : "off")
					+ ", sound " + System.getProperty("cadence.audio", "apple") + ")\n");
			}
			for (String e; (e = EVENTS.poll()) != null; ) out.write(e + "\n");
			if (in > 0 || written > 0) out.write(line + "\n"); // (only while connected to something)
			out.flush();
		} catch (IOException e) {
			ON = false;
			System.out.println("[cadence] net probe: can't write its log (" + e + "); off");
		}
	}

	private static String ping() {
		try {
			var mc = Minecraft.getInstance();
			var c = mc.getConnection();
			if (c == null || mc.player == null) return "-";
			var info = c.getPlayerInfo(mc.player.getUUID());
			return info == null ? "-" : info.getLatency() + " ms";
		} catch (RuntimeException e) {
			return "?";
		}
	}
}
