import unittest
from datetime import date, timedelta
from retention import plan

def names(days, db='meno'):
    d0 = date(2026, 12, 13)
    return [f"meno-{db}-{(d0 - timedelta(days=i)).strftime('%Y%m%d')}T020000Z.dump" for i in range(days)]

class RetentionTest(unittest.TestCase):
    def test_keeps_seven_dailies_and_older_sundays_and_firsts(self):
        n = names(120)
        gone = set(plan(n)); kept = [x for x in n if x not in gone]
        self.assertIn('meno-meno-20261213T020000Z.dump', kept)       # today
        self.assertIn('meno-meno-20261207T020000Z.dump', kept)       # 6 days ago, inside the daily window
        self.assertNotIn('meno-meno-20261205T020000Z.dump', kept)    # a Saturday, outside both windows
        self.assertIn('meno-meno-20261129T020000Z.dump', kept)       # a Sunday, inside the 4 weekly
        self.assertIn('meno-meno-20261101T020000Z.dump', kept)       # first of month, inside the 3 monthly
        self.assertLessEqual(len(kept), 7 + 4 + 3)
    def test_latest_of_the_day_wins_and_foreign_files_are_ignored(self):
        n = ['meno-meno-20261213T020000Z.dump', 'meno-meno-20261213T230000Z.dump', 'notes.txt']
        # only the latest backup of a day counts; the earlier one is a duplicate to delete; notes.txt is never touched
        self.assertEqual(plan(n), ['meno-meno-20261213T020000Z.dump'])

unittest.main() if __name__ == '__main__' else None
