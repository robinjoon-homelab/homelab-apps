#!/usr/bin/env bash
set -euo pipefail

case "${1:?expected load or push}" in
  load)
    cd "$RUNNER_TEMP/image"
    sha256sum image.tar | cmp - image.sha256
    verified="$REGISTRY_IMAGE:$GITHUB_SHA"
    canonical="$verified"
    if [[ "$REGISTRY_IMAGE" != */* ]]; then canonical="library/$verified"; fi
    config_path=$(tar -xOf image.tar manifest.json | jq -er --arg tag "$verified" --arg full "docker.io/$canonical" '
      [.[] | select(any(.RepoTags[]?; . == $tag or . == $full)) | .Config] |
      select(length == 1) | .[0] | select(test("^([a-f0-9]{64}[.]json|blobs/sha256/[a-f0-9]{64})$"))')
    # docker inspect .Id may be a manifest ID with containerd. Both stores save the config bytes.
    config=$(tar -xOf image.tar -- "$config_path" | sha256sum)
    docker load -i image.tar
    docker image inspect "$verified" | jq -e \
      --arg app "$APP_NAME" --arg sha "$GITHUB_SHA" --arg run "$GITHUB_RUN_ID" --arg attempt "$GITHUB_RUN_ATTEMPT" '
      length == 1 and (.[0] |
        .Os == "linux" and .Architecture == "amd64" and (.Config.Labels |
        .["org.opencontainers.image.title"] == $app and .["org.opencontainers.image.revision"] == $sha and
        .["xyz.robinjoon.ci.run"] == $run and (.["xyz.robinjoon.ci.attempt"] |
        test("^[1-9][0-9]*$") and (tonumber <= ($attempt | tonumber)))))' > /dev/null
    docker tag "$verified" "$IMAGE"
    printf 'sha256:%s\n' "${config%% *}" > "$RUNNER_TEMP/verified-config.digest"
    ;;
  push)
    if [[ "${OPERATION:-}" == publish-initial ]]; then
      if [[ "$GITHUB_EVENT_NAME" != workflow_dispatch || "$GITHUB_REF" != refs/heads/main || "$REQUESTED_APP" != "$APP_NAME" ]]; then
        echo "Initial publication requires a targeted main dispatch" >&2
        exit 1
      fi
    else
      : "${HARNESS_ACTIONS_TOKEN:?SMS did not supply the harness credential}"
    fi
    config=$(cat "$RUNNER_TEMP/verified-config.digest")
    [[ "$config" =~ ^sha256:[0-9a-f]{64}$ ]]
    docker push --platform linux/amd64 "$IMAGE" | tee "$RUNNER_TEMP/push.log"
    digest=$(sed -nE 's/^.*digest: (sha256:[0-9a-f]{64}) size: [0-9]+$/\1/p' "$RUNNER_TEMP/push.log")
    [[ "$digest" =~ ^sha256:[0-9a-f]{64}$ ]]
    repository="$REGISTRY_HOST/$REGISTRY_IMAGE"
    docker buildx imagetools inspect --raw "$repository@$digest" | jq -e --arg config "$config" \
      '.schemaVersion == 2 and (.layers | type == "array") and .config.digest == $config' > /dev/null
    printf 'Image: %s\nVerified linux/amd64 registry manifest: %s@%s\n' \
      "$IMAGE" "$repository" "$digest" | tee "$RUNNER_TEMP/release.txt" >> "$GITHUB_STEP_SUMMARY"
    ;;
  *) exit 2 ;;
esac
