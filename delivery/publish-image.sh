#!/usr/bin/env bash
set -euo pipefail

case "${1:?expected load or push}" in
  load)
    cd "$RUNNER_TEMP/image"
    sha256sum image.tar | cmp - image.sha256
    docker load -i image.tar
    verified="$REGISTRY_IMAGE:$GITHUB_SHA"
    docker image inspect "$verified" | jq -e \
      --arg app "$APP_NAME" --arg sha "$GITHUB_SHA" --arg run "$GITHUB_RUN_ID" --arg attempt "$GITHUB_RUN_ATTEMPT" '
      length == 1 and (.[0] |
        .Os == "linux" and .Architecture == "amd64" and (.Config.Labels |
        .["org.opencontainers.image.title"] == $app and .["org.opencontainers.image.revision"] == $sha and
        .["xyz.robinjoon.ci.run"] == $run and (.["xyz.robinjoon.ci.attempt"] |
        test("^[1-9][0-9]*$") and (tonumber <= ($attempt | tonumber)))))' > /dev/null
    docker tag "$verified" "$IMAGE"
    ;;
  push)
    : "${HARNESS_ACTIONS_TOKEN:?SMS did not supply the harness credential}"
    docker push --platform linux/amd64 "$IMAGE" | tee "$RUNNER_TEMP/push.log"
    digest=$(sed -nE 's/^.*digest: (sha256:[0-9a-f]{64}) size: [0-9]+$/\1/p' "$RUNNER_TEMP/push.log")
    [[ "$digest" =~ ^sha256:[0-9a-f]{64}$ ]]
    config=$(docker image inspect "$IMAGE" --format '{{.Id}}')
    repository="$REGISTRY_HOST/$REGISTRY_IMAGE"
    docker buildx imagetools inspect --raw "$repository@$digest" | jq -e --arg config "$config" \
      '.schemaVersion == 2 and .config.digest == $config' > /dev/null
    printf 'Image: %s\nVerified linux/amd64 registry manifest: %s@%s\n' \
      "$IMAGE" "$repository" "$digest" | tee "$RUNNER_TEMP/release.txt" >> "$GITHUB_STEP_SUMMARY"
    ;;
  *) exit 2 ;;
esac
