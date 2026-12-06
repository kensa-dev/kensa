import {Indices} from '@/types/Index';
import {formatMs} from '@/util/formatMs';

export interface ConcurrencyStep { t: number; running: number }

export interface TimingModel {
    wallClockMs: number;
    totalElapsedMs: number;
    speedup: number;
    savedMs: number;
    peak: number;
    steps: ConcurrencyStep[];
}

const MAX_STEPS = 200;

export function collectIntervals(nodes: Indices): [number, number][] {
    const out: [number, number][] = [];
    const walk = (list: Indices) => {
        for (const n of list) {
            if (n.timing) out.push(...n.timing);
            if (n.children) walk(n.children);
        }
    };
    walk(nodes);
    return out;
}

export function computeTiming(intervals: [number, number][]): TimingModel | null {
    if (intervals.length === 0) return null;
    const runStart = Math.min(...intervals.map(([s]) => s));
    const runEnd = Math.max(...intervals.map(([s, e]) => s + e));
    const totalElapsedMs = intervals.reduce((acc, [, e]) => acc + e, 0);
    const wallClockMs = Math.max(runEnd - runStart, 1);

    // Tie order: ends of real tests, then starts, then ends of 0 ms tests. Ends-first dips a 0 ms test to -1; starts-first would make back-to-back tests overlap.
    const events: {t: number; rank: number; delta: number}[] = [];
    for (const [s, e] of intervals) {
        events.push({t: s - runStart, rank: 1, delta: 1});
        events.push({t: s - runStart + e, rank: e === 0 ? 2 : 0, delta: -1});
    }
    events.sort((a, b) => a.t - b.t || a.rank - b.rank);

    let running = 0;
    let peak = 0;
    const raw: ConcurrencyStep[] = [];
    for (const ev of events) {
        running += ev.delta;
        peak = Math.max(peak, running);
        raw.push({t: ev.t, running});
    }

    const steps = raw.length <= MAX_STEPS ? raw : bucket(raw, wallClockMs);
    return {wallClockMs, totalElapsedMs, speedup: totalElapsedMs / wallClockMs, savedMs: totalElapsedMs - wallClockMs, peak, steps};
}

export interface SpeedupTile { label: string; value: string; success: boolean }

export function speedupTile(t: TimingModel): SpeedupTile {
    if (t.speedup > 1) return {label: `parallel speed-up · ${formatMs(t.savedMs)} saved`, value: `${t.speedup.toFixed(1)}×`, success: t.speedup > 1.05};
    return {label: 'no parallel speed-up', value: t.peak > 1 ? `${t.speedup.toFixed(1)}×` : 'sequential', success: false};
}

export function jvmTile(jvms: number | undefined): string | null {
    return jvms !== undefined && jvms > 1 ? `${jvms}` : null;
}

function bucket(raw: ConcurrencyStep[], wallClockMs: number): ConcurrencyStep[] {
    const width = wallClockMs / MAX_STEPS;
    const maxByBucket = new Map<number, number>();
    for (const s of raw) {
        const b = Math.min(Math.floor(s.t / width), MAX_STEPS - 1);
        maxByBucket.set(b, Math.max(maxByBucket.get(b) ?? 0, s.running));
    }
    return [...maxByBucket.entries()].sort((a, b) => a[0] - b[0]).map(([b, running]) => ({t: Math.round(b * width), running}));
}
