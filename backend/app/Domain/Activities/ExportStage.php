<?php

namespace App\Domain\Activities;

/** State for one season, applied only to the daily table. Older records can target a single planting group. */
final class ExportStage
{
    private ?string $greenhouse = null;

    private array $groups = [];

    public function __construct(private bool $multipleGroups) {}

    public function observe(?string $group, ?string $label): void
    {
        if ($label === null) {
            return;
        }
        // Preserve custom names while treating capitalization-only changes as one continuous phase.
        $previous = $this->current($group);
        if ($previous !== null && mb_strtolower($previous) === mb_strtolower($label)) {
            $label = $previous;
        }
        if ($group === null || ! $this->multipleGroups) {
            $this->greenhouse = $label;
            $this->groups = [];
        } else {
            $this->groups[$group] = $label;
        }
    }

    public function current(?string $group): ?string
    {
        return $group !== null ? ($this->groups[$group] ?? $this->greenhouse) : $this->greenhouse;
    }

    /** Normalize only known spellings. Never infer phases from plant age or rewrite stored observations. */
    public static function label(?string $raw): ?string
    {
        $text = trim(preg_replace('/[\s\p{Z}\x{200B}\x{FEFF}]+/u', ' ', $raw ?? ''));
        $key = mb_strtolower($text);
        $key = preg_replace('/^(?:fase|stadia) +/u', '', $key);
        $key = preg_replace('/ *& */u', ' dan ', $key);

        return match ($key) {
            'vegetatif', 'vegetative', 'vegetativ' => 'Vegetatif',
            'generatif', 'generative', 'generativ' => 'Generatif',
            'semai' => 'Semai',
            'persemaian' => 'Persemaian',
            'pertumbuhan akar' => 'Pertumbuhan akar',
            'pertumbuhan tunas' => 'Pertumbuhan tunas',
            'pembugaan', 'pembungaan' => 'Pembungaan',
            'polinasi' => 'Polinasi',
            'pembugaan dan polinasi', 'pembungaan dan polinasi' => 'Pembungaan dan polinasi',
            'pembesaran buah' => 'Pembesaran buah',
            'pembesaran buah dan netting' => 'Pembesaran buah dan netting',
            'pemasakan buah' => 'Pemasakan buah',
            default => $text === '' ? null : $text,
        };
    }
}
