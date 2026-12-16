"""PG17 dump/restore가 동등한 배열 cast를 재구성하는 실제 경계를 고정한다."""
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from verify_db_recovery import normalize_constraint_casts


class RecoveryConstraintTests(unittest.TestCase):
    def test_equivalent_array_and_element_casts_have_equal_comparison(self):
        before = "CHECK (((status)::text = ANY ((ARRAY['ACTIVE'::character varying, 'CANCELLED'::character varying])::text[])))"
        restored = "CHECK (((status)::text = ANY (ARRAY[('ACTIVE'::character varying)::text, ('CANCELLED'::character varying)::text])))"
        self.assertEqual(normalize_constraint_casts(before), normalize_constraint_casts(restored))

    def test_normalization_keeps_allowed_values_and_validation_boundary_distinct(self):
        before = "CHECK (((status)::text = ANY ((ARRAY['ACTIVE'::character varying, 'CANCELLED'::character varying])::text[])))"
        different = "CHECK (((status)::text = ANY (ARRAY[('ACTIVE'::character varying)::text, ('RELEASED'::character varying)::text])))"
        self.assertNotEqual(normalize_constraint_casts(before), normalize_constraint_casts(different))
        self.assertNotEqual(normalize_constraint_casts(before), "CHECK (true)")
