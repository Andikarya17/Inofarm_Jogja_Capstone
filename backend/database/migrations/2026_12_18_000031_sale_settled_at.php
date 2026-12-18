<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Support\Facades\DB;

return new class extends Migration
{
    public function up(): void
    {
        DB::statement("ALTER TABLE sales ADD settled_at DATETIME(6) NULL,
            DROP CHECK sale_down_payment,
            ADD CONSTRAINT sale_down_payment CHECK (down_payment IS NULL OR
                (down_payment > 0 AND down_payment < total_amount AND payment_method IS NOT NULL
                    AND (payment_status = 'unpaid' OR settled_at IS NOT NULL))),
            ADD CONSTRAINT sale_settled_at CHECK (settled_at IS NULL OR payment_status = 'paid')");
    }

    public function down(): void
    {
        if (DB::table('sales')->whereNotNull('settled_at')->orWhere(fn ($q) => $q->where('payment_status', 'paid')->whereNotNull('down_payment'))->exists()) {
            throw new RuntimeException('Masih ada riwayat pelunasan.');
        }
        DB::statement("ALTER TABLE sales DROP CHECK sale_settled_at, DROP CHECK sale_down_payment,
            ADD CONSTRAINT sale_down_payment CHECK (down_payment IS NULL OR
                (payment_status = 'unpaid' AND down_payment > 0 AND down_payment < total_amount AND payment_method IS NOT NULL)),
            DROP COLUMN settled_at");
    }
};
