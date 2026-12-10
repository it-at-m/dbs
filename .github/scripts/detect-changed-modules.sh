#!/usr/bin/env bash
set -euo pipefail

modules=(
  login-webcomponent
  personalization-service
  personalization-webcomponents
  ticketing-eai/api-client-internal
  ticketing-eventing/eventing-service
  ticketing-eventing/handler-core
  ticketing-eventing/mail-handler-service
  ticketing-eventing/dms-handler-service
)

java_modules=(
  personalization-service
  ticketing-eai/api-client-internal
  ticketing-eventing/eventing-service
  ticketing-eventing/handler-core
  ticketing-eventing/mail-handler-service
  ticketing-eventing/dms-handler-service
)

declare -A selected=()
select_all=false
changed_paths=()
diff_file=$(mktemp)
trap 'rm -f "$diff_file"' EXIT

mark_module() {
  selected["$1"]=1
}

load_changed_paths() {
  if git diff --name-only --no-renames -z "$@" > "$diff_file"; then
    mapfile -d '' -t changed_paths < "$diff_file"
  else
    select_all=true
  fi
}

event_name=${GITHUB_EVENT_NAME:?GITHUB_EVENT_NAME is required}
event_path=${GITHUB_EVENT_PATH:?GITHUB_EVENT_PATH is required}

case "$event_name" in
  pull_request)
    base=$(jq -r '.pull_request.base.sha // empty' "$event_path")
    head=$(jq -r '.pull_request.head.sha // empty' "$event_path")
    if [[ -z "$base" || -z "$head" ]] || ! git cat-file -e "${base}^{commit}" 2>/dev/null || ! git cat-file -e "${head}^{commit}" 2>/dev/null; then
      select_all=true
    else
      load_changed_paths "${base}...${head}"
    fi
    ;;
  push)
    before=$(jq -r '.before // empty' "$event_path")
    after=$(jq -r '.after // empty' "$event_path")
    if [[ -z "$before" || -z "$after" || "$before" =~ ^0+$ ]] || ! git cat-file -e "${before}^{commit}" 2>/dev/null || ! git cat-file -e "${after}^{commit}" 2>/dev/null; then
      select_all=true
    else
      load_changed_paths "$before" "$after"
    fi
    ;;
  *)
    select_all=true
    ;;
esac

if [[ "${select_all}" != true ]]; then
  for path in "${changed_paths[@]}"; do
    matched_module=false
    for module in "${modules[@]}"; do
      if [[ "$path" == "$module"/* ]]; then
        mark_module "$module"
        matched_module=true
        break
      fi
    done

    if [[ "$matched_module" != true ]]; then
      select_all=true
      break
    fi

    if [[ "$path" == "personalization-service/api-docs.json" ]]; then
      mark_module personalization-webcomponents
    fi
  done
fi

if [[ "$select_all" == true ]]; then
  for module in "${modules[@]}"; do
    mark_module "$module"
  done
fi

# Changes in shared eventing libraries also affect their consumers.
if [[ -n "${selected[ticketing-eai/api-client-internal]:-}" ]]; then
  mark_module ticketing-eventing/handler-core
fi
if [[ -n "${selected[ticketing-eai/api-client-internal]:-}" || -n "${selected[ticketing-eventing/handler-core]:-}" ]]; then
  mark_module ticketing-eventing/eventing-service
  mark_module ticketing-eventing/mail-handler-service
  mark_module ticketing-eventing/dms-handler-service
fi

build_entries=$(for module in "${modules[@]}"; do
  if [[ -n "${selected[$module]:-}" ]]; then
    image=false
    case "$module" in
      login-webcomponent|personalization-service|personalization-webcomponents|ticketing-eventing/eventing-service|ticketing-eventing/mail-handler-service|ticketing-eventing/dms-handler-service)
        image=true
        ;;
    esac
    jq -cn --arg path "$module" --argjson image "$image" '{"app-path": $path, "build-image": $image}'
  fi
done | jq -s -c '.')

java_entries=$(for module in "${java_modules[@]}"; do
  if [[ -n "${selected[$module]:-}" ]]; then
    jq -cn --arg path "./$module" '{"build-path": $path}'
  fi
done | jq -s -c '.')

javascript_entries=$(for module in login-webcomponent personalization-webcomponents; do
  if [[ -n "${selected[$module]:-}" ]]; then
    jq -cn --arg path "./$module" '{"build-path": $path}'
  fi
done | jq -s -c '.')

build_matrix=$(jq -cn --argjson include "$build_entries" '{include: $include}')
java_matrix=$(jq -cn --argjson include "$java_entries" '{include: $include}')
javascript_matrix=$(jq -cn --argjson include "$javascript_entries" '{include: $include}')
has_java=$(jq -cn --argjson entries "$java_entries" '$entries | length > 0')
has_javascript=$(jq -cn --argjson entries "$javascript_entries" '$entries | length > 0')
has_modules=$(jq -cn --argjson entries "$build_entries" '$entries | length > 0')

{
  printf 'build-matrix=%s\n' "$build_matrix"
  printf 'java-matrix=%s\n' "$java_matrix"
  printf 'javascript-matrix=%s\n' "$javascript_matrix"
  printf 'has-modules=%s\n' "$has_modules"
  printf 'java=%s\n' "$has_java"
  printf 'javascript-typescript-vue=%s\n' "$has_javascript"
  printf 'python=false\n'
} >> "$GITHUB_OUTPUT"
