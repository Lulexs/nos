import math
from time import monotonic

import pygame
import rclpy
from geometry_msgs.msg import Twist
from rclpy.executors import ExternalShutdownException
from rclpy.node import Node
from sensor_msgs.msg import Range

from scene import MAX_RANGE_M, MIN_RANGE_M, DriveScene
from scene_view import SceneView


SENSOR_PERIOD_S = 0.1
COMMAND_TIMEOUT_S = 0.75


class RobotSimulator(Node):
    def __init__(self):
        super().__init__('robot_simulator')
        self.scene = DriveScene()
        self.command_mps = 0.0
        self.last_command_at = None
        self.publisher = self.create_publisher(Range, '/distance', 10)
        self.velocity_subscription = self.create_subscription(
            Twist, '/cmd_vel', self.apply_velocity, 10
        )
        self.timer = self.create_timer(SENSOR_PERIOD_S, self.publish_distance)

    @property
    def has_recent_command(self):
        return (
            self.last_command_at is not None
            and monotonic() - self.last_command_at < COMMAND_TIMEOUT_S
        )

    @property
    def speed_mps(self):
        return self.command_mps if self.has_recent_command else 0.0

    def apply_velocity(self, command):
        if math.isfinite(command.linear.x):
            self.command_mps = command.linear.x
            self.last_command_at = monotonic()

    def reset(self):
        self.scene = DriveScene()
        self.command_mps = 0.0
        self.last_command_at = None

    def publish_distance(self):
        message = Range()
        message.header.stamp = self.get_clock().now().to_msg()
        message.header.frame_id = 'front_sensor'
        message.radiation_type = Range.ULTRASOUND
        message.field_of_view = math.radians(18)
        message.min_range = MIN_RANGE_M
        message.max_range = MAX_RANGE_M
        message.range = max(MIN_RANGE_M, self.scene.distance_m)
        self.publisher.publish(message)


def main():
    pygame.init()
    try:
        rclpy.init()
        simulator = RobotSimulator()
        try:
            view = SceneView()
            clock = pygame.time.Clock()
            while rclpy.ok():
                elapsed_s = clock.tick(60) / 1000
                simulator.scene.advance(simulator.speed_mps, elapsed_s)
                if not view.handle_events(simulator):
                    break
                rclpy.spin_once(simulator, timeout_sec=0)
                view.draw(simulator)
        except (KeyboardInterrupt, ExternalShutdownException):
            pass
        finally:
            simulator.destroy_node()
            rclpy.try_shutdown()
    finally:
        pygame.quit()


if __name__ == '__main__':
    main()
