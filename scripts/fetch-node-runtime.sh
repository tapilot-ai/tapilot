#!/usr/bin/env bash
set -euo pipefail

script_root="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd -P)"
assistant_root="$(cd "${script_root}/.." && pwd -P)"
source "${script_root}/termux-package-cache.sh"

output_directory="${assistant_root}/.cache/native/arm64-v8a"
architecture="${1:-arm64-v8a}"
case "$architecture" in
  arm64-v8a) ;;
  x86_64) output_directory="${assistant_root}/.cache/ci-native/x86_64" ;;
  *) echo "Unsupported runtime architecture: $architecture" >&2; exit 1 ;;
esac
work_directory="${assistant_root}/.cache/node-runtime-work-${architecture}"
staging="${work_directory}/staging"
trap 'rm -rf "${work_directory}"' EXIT

packages=(
  'n/nodejs-lts/nodejs-lts_24.23.0_aarch64.deb 28e23c835d723a70b75cfd3d530b4e4231c0e53c6d2ffa6426f77d0d9cb19b64'
  'c/c-ares/c-ares_1.34.9_aarch64.deb 623d84855e176f3f2a415d24c0e1d2f529356f4b5439bb3313e6d7ff0da4585c'
  'libc/libc++/libc++_30_aarch64.deb 53d0b84a7ba7459024257cb94d5b136fe13ef858567f65a8064b35950799f2ca'
  'libi/libicu/libicu_79.1_aarch64.deb 83c980a010e957738e3567127801d66a1b9bd7e404a4fda98788048ee57d606c'
  'libs/libsqlite/libsqlite_3.55.0_aarch64.deb 0c8374c392f60b43eb61437dae1b30d1a45807960a6b80f356a398b6b722ea3a'
  'o/openssl/openssl_1%3A3.6.5_aarch64.deb a2fb7856875e63ef6b90442752e05974813372c3ca86d2513a78ea43c67a0f8b'
  'z/zlib/zlib_1.4_aarch64.deb e3027565ae50bcd8ba5113c988b589754ae192c9cc3e6afbe3e4ed7c06b2598e'
)


# Verification-only emulator runtime, pinned from the same Termux package index.
if [[ "$architecture" == x86_64 ]]; then
  packages=(
    'n/nodejs-lts/nodejs-lts_24.23.0_x86_64.deb 687e8adbd4090962a932a6471d74c6ab584c5241b7834078d59649b640f25878'
    'c/c-ares/c-ares_1.34.9_x86_64.deb ac96c37fcc9181d1a7095f60485457fe6c3d784a83b0e8e6e7af9b3bfceda237'
    'libc/libc++/libc++_30_x86_64.deb c9bcd9a8067a19c9c0e4893a72d314a2e37d6b67ce8dd05c67b9bbacad044b4f'
    'libi/libicu/libicu_79.1_x86_64.deb 541410d7b425ebde5d4027c86218081925b15dc1e5cffaa45449bdc4b2256251'
    'libs/libsqlite/libsqlite_3.55.0_x86_64.deb 442ae4df82e7777b04f04678de190a63dad8bed5ba8fde07bfa1cfdd55c419a9'
    'o/openssl/openssl_1%3A3.6.5_x86_64.deb 540f144592d23d35672976e175ede1b5d8cf464f153f646df5d4e6dcd8491a15'
    'z/zlib/zlib_1.4_x86_64.deb 55ab8f16e492d6ed03c2e2bf701af52cf54a313442dd7adedd3d6f3e3eba2e4f'
  )
fi

rm -rf "${staging}"
mkdir -p "${staging}/lib"
unpack_root="${work_directory}/unpack"
for spec in "${packages[@]}"; do
  read -r entry sha256 <<< "${spec}"
  package="$(fetch_termux_package "${entry}" "${sha256}")"
  extract_termux_package "${package}" "${unpack_root}/$(basename "${entry}")"
done

prefix='data/data/com.termux/files/usr'
node_binary="$(find "${unpack_root}" -path "*/${prefix}/bin/node" -type f -print -quit)"
if [[ -z "${node_binary}" ]]; then
  echo 'nodejs-lts package did not contain bin/node' >&2
  exit 1
fi
cp "${node_binary}" "${staging}/node"
for library_name in libz.so.1.4 libcares.so libsqlite3.so.3.55.0 \
  libcrypto.so.3 libssl.so.3 libicui18n.so.79.1 libicuuc.so.79.1 \
  libicudata.so.79.1 libc++_shared.so; do
  library="$(find "${unpack_root}" -path "*/${prefix}/lib/${library_name}" -type f -print -quit)"
  if [[ -z "${library}" ]]; then
    echo "Termux packages did not contain ${library_name}" >&2
    exit 1
  fi
  cp "${library}" "${staging}/lib/${library_name}"
done

python3 "${script_root}/patch-node-elf.py" "${staging}" "${output_directory}"
notice_directory="${assistant_root}/app/src/main/assets/third-party/native"
if [[ "$architecture" == x86_64 ]]; then
  notice_directory="${assistant_root}/.cache/ci-native-assets/third-party/native-x86_64"
fi
node "${script_root}/third-party-notices.mjs" native "${unpack_root}" \
  "${notice_directory}"
echo "Node runtime ready at ${output_directory}"
