from dataclasses import dataclass


LANE_LENGTH_M = 5.0
MIN_RANGE_M = 0.05
MAX_RANGE_M = LANE_LENGTH_M
ROBOT_LENGTH_M = 0.48
OBSTACLE_WIDTH_M = 0.18


@dataclass
class DriveScene:
    robot_front_m: float = 0.65
    obstacle_front_m: float = 1.95

    @property
    def distance_m(self):
        return self.obstacle_front_m - self.robot_front_m

    def move_obstacle(self, position_m):
        nearest = self.robot_front_m + MIN_RANGE_M
        farthest = LANE_LENGTH_M - OBSTACLE_WIDTH_M
        self.obstacle_front_m = max(nearest, min(position_m, farthest))

    def advance(self, speed_mps, elapsed_s):
        next_position = self.robot_front_m + speed_mps * elapsed_s
        nearest = ROBOT_LENGTH_M
        farthest = self.obstacle_front_m - MIN_RANGE_M
        self.robot_front_m = max(nearest, min(next_position, farthest))
