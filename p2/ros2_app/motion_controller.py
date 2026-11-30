import math

import rclpy
from geometry_msgs.msg import Twist
from rclpy.executors import ExternalShutdownException
from rclpy.node import Node
from sensor_msgs.msg import Range


class MotionController(Node):
    def __init__(self):
        super().__init__('motion_controller')
        self.stop_distance_m = 0.50
        self.forward_speed_mps = 0.20
        self.last_speed_mps = None

        self.publisher = self.create_publisher(Twist, '/cmd_vel', 10)
        self.subscription = self.create_subscription(
            Range, '/distance', self.handle_distance, 10
        )

    def handle_distance(self, reading):
        command = Twist()
        valid_range = math.isfinite(reading.range) and (
            reading.min_range <= reading.range <= reading.max_range
        )
        if valid_range and reading.range > self.stop_distance_m:
            command.linear.x = self.forward_speed_mps

        self.publisher.publish(command)
        if command.linear.x != self.last_speed_mps:
            self.get_logger().info(
                f'Distance: {reading.range:.2f} m | '
                f'Forward command: {command.linear.x:.2f} m/s'
            )
            self.last_speed_mps = command.linear.x


def main():
    rclpy.init()
    node = MotionController()
    try:
        rclpy.spin(node)
    except (KeyboardInterrupt, ExternalShutdownException):
        pass
    finally:
        node.destroy_node()
        rclpy.try_shutdown()


if __name__ == '__main__':
    main()
