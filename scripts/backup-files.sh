#!/usr/bin/env bash
# Backup lampiran privat; simpan arsip di luar webroot dan direktori sumber.
set -euo pipefail
out_dir=${1:?"pakai: backup-files.sh <direktori-keluaran> <berkas-env>"}
env_file=${2:?"pakai: backup-files.sh <direktori-keluaran> <berkas-env>"}
retention_days=${RETENTION_DAYS:-14}
[ -f "$env_file" ] || { echo 'Berkas env tidak ditemukan.' >&2; exit 2; }
private_root=${FINANCE_PRIVATE_ROOT:-}
if [ -z "$private_root" ]; then
    private_root=$(sed -n 's/^[[:space:]]*FINANCE_PRIVATE_ROOT[[:space:]]*=[[:space:]]*//p' "$env_file" | tail -n 1 | tr -d '\r')
    private_root=${private_root%\"}; private_root=${private_root#\"}; private_root=${private_root%\'}; private_root=${private_root#\'}
fi
private_root=${private_root:-"$(dirname "$env_file")/storage/app/private/finance-v2"}
[ -d "$private_root" ] || { echo 'Folder lampiran privat tidak ditemukan.' >&2; exit 2; }
umask 077
mkdir -p "$out_dir"
private_root=$(cd "$private_root" && pwd -P)
out_dir=$(cd "$out_dir" && pwd -P)
case "$out_dir/" in "$private_root/"*) echo 'Folder backup harus di luar folder lampiran.' >&2; exit 2;; esac
file="$out_dir/inofarm-files-$(date +%Y%m%d-%H%M%S).tar.gz"
[ ! -e "$file" ] || { echo 'Nama cadangan sudah ada.' >&2; exit 2; }
temp=$(mktemp "$out_dir/.inofarm-files-XXXXXX")
trap 'rm -f "$temp" "$temp.sha256"' EXIT
tar -czf "$temp" -C "$private_root" .
hash=$(sha256sum "$temp" | cut -d' ' -f1)
printf '%s  %s\n' "$hash" "$(basename "$file")" > "$temp.sha256"
mv "$temp" "$file"
mv "$temp.sha256" "$file.sha256"
find "$out_dir" -maxdepth 1 -type f -name 'inofarm-files-*.tar.gz*' -mtime +"$retention_days" -delete
printf '%s\n%s\n' "$file" "$hash"
