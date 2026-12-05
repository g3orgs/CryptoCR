"""Check the CQR1 draft's 0/1/2-erasure equations for every group size."""

from itertools import combinations
from functools import reduce


def mul(a: int, b: int) -> int:
    result = 0
    while b:
        if b & 1:
            result ^= a
        a <<= 1
        if a & 0x100:
            a ^= 0x11D
        b >>= 1
    return result


def div(a: int, b: int) -> int:
    assert b != 0
    return mul(a, INV[b])


INV = [0] + [next(x for x in range(1, 256) if mul(b, x) == 1) for b in range(1, 256)]


def recover(shards: list[bytes | None], k: int, r: int) -> list[bytes]:
    data = shards[:k]
    missing = [i for i, shard in enumerate(data) if shard is None]
    if not missing:
        return [shard for shard in data if shard is not None]
    if len(missing) > r:
        raise ValueError("not enough parity")
    p0 = shards[k] if r >= 1 else None
    p1 = shards[k + 1] if r >= 2 else None
    if len(missing) == 2 and (p0 is None or p1 is None):
        raise ValueError("not enough parity")
    if len(missing) == 1 and p0 is None and p1 is None:
        raise ValueError("not enough parity")

    size = len(next(shard for shard in shards if shard is not None))
    output = [bytearray(shard) if shard is not None else bytearray(size) for shard in data]
    for j in range(size):
        known_xor = 0
        known_weighted = 0
        for i, shard in enumerate(data):
            if shard is not None:
                known_xor ^= shard[j]
                known_weighted ^= mul(i + 1, shard[j])
        if len(missing) == 1:
            i = missing[0]
            output[i][j] = p0[j] ^ known_xor if p0 is not None else div(p1[j] ^ known_weighted, i + 1)
        else:
            i, h = missing
            s0 = p0[j] ^ known_xor
            s1 = p1[j] ^ known_weighted
            output[i][j] = div(s1 ^ mul(h + 1, s0), (i + 1) ^ (h + 1))
            output[h][j] = s0 ^ output[i][j]
    return [bytes(shard) for shard in output]


def main() -> None:
    checks = 0
    for k in range(1, 7):
        # Fixed, nontrivial bytes exercise every field value without random fixtures.
        data = [bytes(((i * 73 + j * 91 + i * j) & 255) for j in range(256)) for i in range(k)]
        p0 = bytes(reduce(lambda x, y: x ^ y, (shard[j] for shard in data), 0) for j in range(256))
        p1 = bytes(reduce(lambda x, y: x ^ y, (mul(i + 1, shard[j]) for i, shard in enumerate(data)), 0) for j in range(256))
        for r in range(3):
            full = data + [p0, p1][:r]
            for lost_count in range(r + 1):
                for lost in combinations(range(len(full)), lost_count):
                    available = [None if i in lost else shard for i, shard in enumerate(full)]
                    assert recover(available, k, r) == data, (k, r, lost)
                    checks += 1
    print(f"CQR1 parity: {checks} loss patterns OK")


if __name__ == "__main__":
    main()
