-- Extra machine channels (ink levels, pressure, power...) as a JSON object per telemetry point.
ALTER TABLE telemetry ADD COLUMN metrics text;
