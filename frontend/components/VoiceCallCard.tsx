"use client";

import { useEffect, useRef, useState } from "react";

interface VoiceCallLine {
  from: "caller" | "agent";
  /** Seconds into the clip where this line starts, from voice/landing-demo/cues.json. */
  at: number;
  text: string;
}

interface VoiceCallCardProps {
  label: string;
  name: string;
  callerLabel: string;
  agentLabel: string;
  idle: string;
  live: string;
  paused: string;
  ended: string;
  playLabel: string;
  pauseLabel: string;
  replayLabel: string;
  src: string;
  durationSeconds: number;
  transcript: VoiceCallLine[];
}

/** Staggered start times for the waveform bars, so they ripple rather than pulse as one. */
const VOICE_BARS = Array.from({ length: 18 }, (_, i) => i * 80);

function clock(seconds: number) {
  const s = Math.max(0, Math.floor(seconds));
  return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, "0")}`;
}

/**
 * The landing page's "hear a real call" card. Plays a generated demo call
 * (voice/landing-demo/generate-call-demo.py) and highlights the line being spoken.
 *
 * Every transcript line is rendered from first paint and only its opacity changes —
 * the card is at its final height before anything plays, so playback never reflows
 * the section, and screen readers get the whole conversation without pressing play.
 */
export default function VoiceCallCard({
  label,
  name,
  callerLabel,
  agentLabel,
  idle,
  live,
  paused,
  ended,
  playLabel,
  pauseLabel,
  replayLabel,
  src,
  durationSeconds,
  transcript,
}: VoiceCallCardProps) {
  const audioRef = useRef<HTMLAudioElement>(null);
  const [playing, setPlaying] = useState(false);
  const [finished, setFinished] = useState(false);
  const [time, setTime] = useState(0);

  useEffect(() => {
    const audio = audioRef.current;
    if (!audio) return;
    const onTime = () => setTime(audio.currentTime);
    const onEnd = () => {
      setPlaying(false);
      setFinished(true);
      setTime(durationSeconds);
    };
    const onPause = () => setPlaying(false);
    const onPlay = () => {
      setPlaying(true);
      setFinished(false);
    };
    audio.addEventListener("timeupdate", onTime);
    audio.addEventListener("ended", onEnd);
    audio.addEventListener("pause", onPause);
    audio.addEventListener("play", onPlay);
    return () => {
      audio.removeEventListener("timeupdate", onTime);
      audio.removeEventListener("ended", onEnd);
      audio.removeEventListener("pause", onPause);
      audio.removeEventListener("play", onPlay);
    };
  }, [durationSeconds]);

  function toggle() {
    const audio = audioRef.current;
    if (!audio) return;
    if (playing) {
      audio.pause();
      return;
    }
    if (finished) {
      audio.currentTime = 0;
      setTime(0);
    }
    void audio.play();
  }

  // The line currently being spoken: the last one whose cue has passed.
  let spoken = -1;
  if (playing || (time > 0 && !finished)) {
    for (let i = 0; i < transcript.length; i++) {
      if (time >= transcript[i].at) spoken = i;
    }
  }

  const status = finished ? ended : playing ? live : time > 0 ? paused : idle;
  const shown = playing || (time > 0 && !finished) ? time : durationSeconds;
  const progress = durationSeconds > 0 ? Math.min(100, (time / durationSeconds) * 100) : 0;
  const buttonLabel = playing ? pauseLabel : finished ? replayLabel : playLabel;

  return (
    <div className="bg-[#0b141a] rounded-3xl p-7 shadow-xl">
      <p className="text-[10px] font-semibold tracking-[0.14em] text-[#8696a0]">{label}</p>
      <p className="mt-2 text-lg font-semibold text-white">{name}</p>
      <p className="mt-1 flex items-center gap-2 text-sm text-[#25D366]">
        <span
          className={`w-1.5 h-1.5 rounded-full bg-[#25D366] ${
            playing ? "animate-pulse motion-reduce:animate-none" : ""
          }`}
          aria-hidden="true"
        />
        {status} · {clock(shown)}
      </p>

      <div className="my-5 flex items-center gap-4">
        <button
          type="button"
          onClick={toggle}
          aria-label={buttonLabel}
          className="shrink-0 w-12 h-12 rounded-full bg-[#25D366] text-[#0b141a] flex items-center justify-center hover:bg-[#1ebe5d] transition-colors focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#25D366]"
        >
          <svg viewBox="0 0 24 24" className="w-6 h-6" fill="currentColor" aria-hidden="true">
            {playing ? (
              <path d="M8 5h3v14H8zM13 5h3v14h-3z" />
            ) : finished ? (
              <path d="M12 5V1L7 6l5 5V7a6 6 0 1 1-6 6H4a8 8 0 1 0 8-8z" />
            ) : (
              <path d="M8 5v14l11-7z" />
            )}
          </svg>
        </button>

        <div className="flex-1">
          <div className="flex h-9 items-center gap-[3px]" aria-hidden="true">
            {VOICE_BARS.map((delay) => (
              <span
                key={delay}
                data-playing={playing}
                className="voice-bar w-[3px] h-full origin-center rounded-full bg-[#25D366]"
                style={{ animationDelay: `${delay}ms` }}
              />
            ))}
          </div>
          <div className="mt-2 h-1 rounded-full bg-white/10" aria-hidden="true">
            <div
              className="h-full rounded-full bg-[#25D366] transition-[width] duration-200 ease-linear"
              style={{ width: `${progress}%` }}
            />
          </div>
        </div>
      </div>

      <div className="flex flex-col gap-3">
        {transcript.map((line, i) => (
          <div key={i} className="flex gap-3">
            <span
              className={`shrink-0 w-14 pt-0.5 text-[10px] font-bold tracking-wider ${
                line.from === "agent" ? "text-[#25D366]" : "text-[#8696a0]"
              }`}
            >
              {line.from === "agent" ? agentLabel : callerLabel}
            </span>
            <p
              className={`text-sm text-[#d1d7db] leading-relaxed transition-opacity duration-300 ${
                spoken === -1 || spoken === i ? "opacity-100" : "opacity-60"
              }`}
            >
              {line.text}
            </p>
          </div>
        ))}
      </div>

      <audio ref={audioRef} src={src} preload="none" />
    </div>
  );
}
