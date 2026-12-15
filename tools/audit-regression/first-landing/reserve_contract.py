"""Test-only reference model; NOT evidence of Minecraft chunk-write durability."""
from dataclasses import dataclass
import unittest

REVISION = 1

@dataclass(frozen=True)
class Chunk:
    native_blocks: int = 0
    reserve_blocks: int = 0
    revision: int | None = None

def propose(chunk, *, accepted_world, valid_plot, quota=4):
    """Compute a full next snapshot; no mutation on failure or unknown revisions."""
    if not accepted_world or not valid_plot or chunk.revision is not None:
        return chunk
    return Chunk(chunk.native_blocks, max(0, quota - chunk.native_blocks), REVISION)

class PersistReserve(unittest.TestCase):
    def test_crash_before_write_replays_exact_plan(self):
        disk = Chunk(2)
        planned = propose(disk, accepted_world=True, valid_plot=True)
        self.assertEqual(planned, Chunk(2, 2, REVISION))
        self.assertEqual(propose(disk, accepted_world=True, valid_plot=True), planned)

    def test_committed_then_mined_and_reopened_by_another_player(self):
        disk = propose(Chunk(2), accepted_world=True, valid_plot=True)
        self.assertEqual(propose(disk, accepted_world=True, valid_plot=True), disk)
        disk = Chunk(0, 0, disk.revision)
        self.assertEqual(propose(disk, accepted_world=True, valid_plot=True), disk)

    def test_old_or_rejected_identity_does_not_modify_chunk(self):
        disk = Chunk(1)
        self.assertEqual(propose(disk, accepted_world=False, valid_plot=True), disk)

    def test_blocked_plot_is_neither_consumed_nor_modified(self):
        disk = Chunk(1)
        self.assertEqual(propose(disk, accepted_world=True, valid_plot=False), disk)

    def test_unknown_and_old_revision_fail_closed(self):
        for value in (0, REVISION + 1):
            disk = Chunk(1, 0, value)
            self.assertEqual(propose(disk, accepted_world=True, valid_plot=True), disk)

    def test_sufficient_native_blocks_consume_entitlement_without_placement(self):
        disk = propose(Chunk(6), accepted_world=True, valid_plot=True)
        self.assertEqual(disk, Chunk(6, 0, REVISION))

if __name__ == "__main__":
    unittest.main()
