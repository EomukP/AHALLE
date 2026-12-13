# SPDX-License-Identifier: GPL-2.0-only
import lzma, sys
sys.stdout.buffer.write(lzma.decompress(sys.stdin.buffer.read()))
