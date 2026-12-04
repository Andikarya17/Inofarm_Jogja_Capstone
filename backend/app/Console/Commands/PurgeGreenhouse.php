<?php

namespace App\Console\Commands;

use App\Domain\Cultivation\GreenhousePurge;
use Illuminate\Console\Command;
use Illuminate\Support\Facades\DB;
use Throwable;

/**
 * Laptop-only cleanup of trial greenhouses that already hold records (2 Dec 2026). Without --execute it only prints
 * what would go; with it, the owner types each greenhouse name and each one is purged in its own transaction.
 */
final class PurgeGreenhouse extends Command
{
    protected $signature = 'inofarm:purge-greenhouse {greenhouse_id* : Greenhouse UUID} {--execute : Delete for real after typing each name} {--include-finance : Also delete sales, costs, assets and reports}';
    protected $description = 'Purge trial greenhouses with all their records. Dry run unless --execute. Back up first.';

    public function handle(GreenhousePurge $purge): int
    {
        if (app()->environment('testing') && DB::getDatabaseName() !== 'inofarm_test') {
            $this->error('Ditolak: lingkungan testing harus memakai inofarm_test.');

            return self::FAILURE;
        }
        $ids = array_values(array_unique(array_map('strtolower', $this->argument('greenhouse_id'))));
        $execute = (bool) $this->option('execute');
        $finance = (bool) $this->option('include-finance');
        $this->line('Database: '.DB::getDatabaseName().($execute ? '' : ' (Dry run: tidak ada yang ditulis)'));
        $names = [];
        $refused = false;
        $together = $purge->farmsPurgedTogether($ids);
        foreach ($ids as $id) {
            $name = DB::table('greenhouses')->where('id', $id)->value('name');
            if ($name === null) {
                $this->error($id.': greenhouse tidak ditemukan.');
                $refused = true;
                continue;
            }
            $names[$id] = $name;
            $plan = $purge->plan($id);
            $this->newLine();
            $this->info($name.' ('.$id.')');
            $this->table(['tabel', 'baris'], collect($plan['tables'])->filter()->map(fn ($count, $table) => [$table, $count])->values()->all());
            foreach ($plan['farm_seasons'] as $farm) {
                $this->line('Musim kebun: '.$farm['name'].($farm['last_member'] ? ' (satu-satunya anggota)' : ' (anggota lain tetap)'));
            }
            foreach ($purge->refusals($id, $finance, $together) as $reason) {
                $this->error('Ditolak: '.$reason);
                $refused = true;
            }
        }
        if ($refused) {
            return self::FAILURE;
        }
        if (! $execute) {
            $this->newLine();
            $this->line('Dry run selesai. Jalankan lagi dengan --execute sesudah backup.');

            return self::SUCCESS;
        }
        $skipped = 0;
        foreach ($names as $id => $name) {
            $typed = (string) $this->ask('Ketik nama greenhouse "'.$name.'" untuk menghapusnya');
            if ($typed !== $name) {
                $this->warn($name.' dilewati: nama tidak cocok.');
                $skipped++;
                continue;
            }
            try {
                $purge->purge($id, null, $finance, $together);
            } catch (Throwable $e) {
                $this->error($name.' gagal, tidak ada yang dihapus: '.$e->getMessage());

                return self::FAILURE;
            }
            $this->info($name.' dihapus.');
        }
        if ($skipped > 0) {
            // A skipped greenhouse must not look like a finished cleanup to a script or a tired operator.
            $this->error($skipped.' greenhouse dilewati dan tidak dihapus.');

            return self::FAILURE;
        }

        return self::SUCCESS;
    }
}
