<?php

namespace Tests\Unit;

use App\Domain\Activities\ExportStage;
use PHPUnit\Framework\TestCase;

final class ExportStageTest extends TestCase
{
    public function test_group_observations_do_not_change_another_group_or_the_whole_greenhouse(): void
    {
        $stage = new ExportStage(true);
        $stage->observe('a', 'Semai');
        $this->assertNull($stage->current('b'));
        $this->assertNull($stage->current(null));
        $stage->observe(null, 'Vegetatif');
        $stage->observe('b', 'Generatif');
        $this->assertSame('Vegetatif', $stage->current('a'));
        $this->assertSame('Vegetatif', $stage->current(null));
        $this->assertSame('Generatif', $stage->current('b'));
        $stage->observe(null, 'Pembungaan');
        $this->assertSame('Pembungaan', $stage->current('b'));
    }

    public function test_known_names_are_normalized_and_unknown_labels_remain_literal(): void
    {
        $this->assertNull(ExportStage::label(" \t\u{00a0}"));
        $this->assertSame('Vegetatif', ExportStage::label("STADIA\u{00a0}Vegetatif"));
        $this->assertSame('Pembesaran buah dan netting', ExportStage::label('Pembesaran  buah & Netting'));
        $this->assertSame('Pembungaan dan polinasi', ExportStage::label('pembugaan dan polinasi'));
        $this->assertSame('Generatif awal', ExportStage::label('Generatif awal'));
        $stage = new ExportStage(false);
        $stage->observe('a', 'Fase uji A');
        $stage->observe('a', 'FASE UJI A');
        $stage->observe('a', null);
        $this->assertSame('Fase uji A', $stage->current(null));
    }
}
