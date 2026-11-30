import pygame

from scene import LANE_LENGTH_M, OBSTACLE_WIDTH_M, ROBOT_LENGTH_M


SCREEN_SIZE = (900, 420)
TRACK_LEFT = 55
TRACK_RIGHT = 845
TRACK_CENTER = 213
PIXELS_PER_METER = (TRACK_RIGHT - TRACK_LEFT) / LANE_LENGTH_M

BACKGROUND = (221, 232, 212)
TRACK = (247, 245, 225)
INK = (43, 51, 39)
BLUE = (86, 143, 182)
ORANGE = (217, 139, 66)


def track_x(position_m):
    return round(TRACK_LEFT + position_m * PIXELS_PER_METER)


class SceneView:
    def __init__(self):
        self.screen = pygame.display.set_mode(SCREEN_SIZE)
        pygame.display.set_caption("ROS 2 Robot Demo")
        self.title = pygame.font.Font(None, 39)
        self.body = pygame.font.Font(None, 25)
        self.small = pygame.font.Font(None, 21)
        self.reset_button = pygame.Rect(727, 339, 118, 37)
        self.drag_offset_px = None

    def center_text(self, font, label, center):
        text = font.render(label, True, INK)
        self.screen.blit(text, text.get_rect(center=center))

    def obstacle_rect(self, scene):
        return pygame.Rect(
            track_x(scene.obstacle_front_m), TRACK_CENTER - 25,
            round(OBSTACLE_WIDTH_M * PIXELS_PER_METER), 50,
        )

    def handle_events(self, simulator):
        for event in pygame.event.get():
            if event.type == pygame.QUIT:
                return False
            elif event.type == pygame.KEYDOWN:
                if event.key == pygame.K_ESCAPE:
                    return False
                if event.key == pygame.K_r:
                    simulator.reset()
                    self.drag_offset_px = None
            elif event.type == pygame.MOUSEBUTTONDOWN and event.button == 1:
                if self.reset_button.collidepoint(event.pos):
                    simulator.reset()
                    self.drag_offset_px = None
                    continue
                obstacle = self.obstacle_rect(simulator.scene)
                if obstacle.inflate(12, 10).collidepoint(event.pos):
                    self.drag_offset_px = event.pos[0] - obstacle.left
            elif event.type == pygame.MOUSEBUTTONUP and event.button == 1:
                self.drag_offset_px = None
            elif event.type == pygame.MOUSEMOTION and self.drag_offset_px is not None:
                obstacle_x = event.pos[0] - self.drag_offset_px
                simulator.scene.move_obstacle((obstacle_x - TRACK_LEFT) / PIXELS_PER_METER)
        return True

    def draw(self, simulator):
        self.screen.fill(BACKGROUND)
        self.center_text(self.title, "Robot obstacle demo", (450, 53))
        speed = simulator.speed_mps
        if simulator.has_recent_command:
            state = "Moving" if speed != 0.0 else "Stopped"
        else:
            state = "Waiting for controller"
        self.center_text(
            self.body,
            f"Distance: {simulator.scene.distance_m:.2f} m     Speed: {speed:.2f} m/s     {state}",
            (450, 89),
        )

        self.draw_track(simulator.scene)
        hint = self.small.render("Drag the orange obstacle.   Esc quits.", True, INK)
        self.screen.blit(hint, (TRACK_LEFT, 350))
        hovered = self.reset_button.collidepoint(pygame.mouse.get_pos())
        pygame.draw.rect(self.screen, (191, 208, 181) if hovered else TRACK, self.reset_button)
        pygame.draw.rect(self.screen, INK, self.reset_button, width=2)
        self.center_text(self.body, "Reset (R)", self.reset_button.center)
        pygame.display.flip()

    def draw_track(self, scene):
        lane = pygame.Rect(TRACK_LEFT, 156, TRACK_RIGHT - TRACK_LEFT, 116)
        pygame.draw.rect(self.screen, TRACK, lane)
        pygame.draw.rect(self.screen, INK, lane, width=2)
        front_x = track_x(scene.robot_front_m)
        robot = pygame.Rect(
            track_x(scene.robot_front_m - ROBOT_LENGTH_M),
            TRACK_CENTER - 16, round(ROBOT_LENGTH_M * PIXELS_PER_METER), 32,
        )
        obstacle = self.obstacle_rect(scene)

        for x in range(front_x, obstacle.left, 10):
            pygame.draw.line(self.screen, INK, (x, TRACK_CENTER),
                             (min(x + 5, obstacle.left), TRACK_CENTER))

        pygame.draw.rect(self.screen, BLUE, robot, border_radius=4)
        pygame.draw.rect(self.screen, INK, robot, width=2, border_radius=4)
        for x in (robot.left + 13, robot.right - 13):
            pygame.draw.rect(self.screen, INK, (x - 6, robot.top - 3, 12, 6))
            pygame.draw.rect(self.screen, INK, (x - 6, robot.bottom - 3, 12, 6))
        pygame.draw.circle(self.screen, TRACK, (front_x - 6, TRACK_CENTER), 3)
        pygame.draw.rect(self.screen, ORANGE, obstacle)
        pygame.draw.rect(self.screen, INK, obstacle, width=2)
        pygame.draw.line(self.screen, INK, (obstacle.left + 4, obstacle.top + 4),
                         (obstacle.right - 5, obstacle.bottom - 5), 2)

        for position_m in range(int(LANE_LENGTH_M) + 1):
            x = track_x(position_m)
            pygame.draw.line(self.screen, INK, (x, lane.bottom), (x, lane.bottom + 7), 2)
            self.center_text(self.small, f"{position_m} m", (x, 295))
