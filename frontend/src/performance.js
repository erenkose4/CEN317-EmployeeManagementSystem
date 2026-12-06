export const PERFORMANCE_PERIODS = ['Q1', 'Q2', 'Q3', 'Q4', 'ANNUAL'];

export function recordPercent(record) {
  const sum =
    record.quality_score +
    record.productivity_score +
    record.teamwork_score +
    record.communication_score +
    record.initiative_score;
  return Math.round(sum * 4);
}
