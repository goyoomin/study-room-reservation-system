"""PR 출발 브랜치를 잘못 허용하거나 정상 경로를 막는 회귀를 검증한다."""
import unittest
from scripts.check_pr_source import allowed_pr

REPO = 'goyoomin/study-room-reservation-system'


def event(head, base, head_repo=REPO):
    return {'pull_request': {
        'head': {'ref': head, 'repo': {'full_name': head_repo}},
        'base': {'ref': base, 'repo': {'full_name': REPO}},
    }}


class SourcePolicyTests(unittest.TestCase):
    def test_personal_features_to_dev(self):
        for head in ['wonjin/feature-a01-design', 'yumin/feature-room-list']:
            with self.subTest(head=head):
                self.assertTrue(allowed_pr(event(head, 'dev')))

    def test_release_to_main(self):
        self.assertTrue(allowed_pr(event('dev', 'main')))

    def test_explicit_release_sync_to_dev(self):
        self.assertTrue(allowed_pr(event('main', 'dev')))

    def test_feature_cannot_skip_dev(self):
        self.assertFalse(allowed_pr(event('wonjin/feature-a01-design', 'main')))

    def test_unapproved_names_and_targets(self):
        for head, base in [('random', 'dev'), ('wonjin', 'dev'), ('dev', 'dev'),
                           ('yumin/feature-', 'dev'), ('dev', 'other')]:
            with self.subTest(head=head, base=base):
                self.assertFalse(allowed_pr(event(head, base)))

    def test_fork_cannot_impersonate_team_branch(self):
        self.assertFalse(allowed_pr(event('wonjin/feature-a01-design', 'dev', 'outsider/fork')))

    def test_missing_metadata_fails_closed(self):
        for data in [{}, {'pull_request': {}}, {'pull_request': None}]:
            with self.subTest(data=data):
                self.assertFalse(allowed_pr(data))
