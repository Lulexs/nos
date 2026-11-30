FROM osrf/ros:jazzy-desktop

RUN apt-get update \
    && apt-get install -y --no-install-recommends fonts-dejavu-core python3-pygame \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app
COPY distance_sensor.py motion_controller.py scene.py scene_view.py run_pair.sh ./
ENV PYGAME_HIDE_SUPPORT_PROMPT=1 SDL_AUDIODRIVER=dummy ROS_AUTOMATIC_DISCOVERY_RANGE=LOCALHOST
CMD ["bash", "/app/run_pair.sh"]
