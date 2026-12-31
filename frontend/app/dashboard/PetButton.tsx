import BotAvatar from "@/components/BotAvatar";
import type { PetLook } from "@/lib/assistant-pets";

/** The pet that jumps into the phone when pressed, beside the line that says so. */
export default function PetButton({
  ref,
  jumping,
  name,
  avatarUrl,
  look,
  hint,
  consentId,
  onPress,
}: {
  ref: React.Ref<HTMLButtonElement>;
  jumping: boolean;
  name: string;
  avatarUrl: string | null;
  look: PetLook | null;
  hint: string;
  /** The text the press agrees to, read out with the button. */
  consentId: string;
  onPress: () => void;
}) {
  return (
    <div className="mt-4 flex items-center gap-4">
      <button
        ref={ref}
        type="button"
        aria-label={hint}
        aria-describedby={consentId}
        aria-disabled={jumping || undefined}
        onClick={onPress}
        className="relative z-10 inline-flex shrink-0 cursor-pointer touch-manipulation select-none rounded-3xl focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]"
      >
        <BotAvatar name={name} avatarUrl={avatarUrl} pet={look} className="w-24 h-24 sm:w-28 sm:h-28" live walking={jumping} />
      </button>
      <p
        aria-hidden="true"
        className={`text-sm font-medium text-zinc-700 transition-opacity dark:text-zinc-200 ${jumping ? "opacity-0" : ""}`}
      >
        {hint}
      </p>
    </div>
  );
}
